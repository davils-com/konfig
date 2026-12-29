/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.davils.konfig.store.internal

import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.KeyValueChange
import com.davils.konfig.store.storage.KeyValueListing
import com.davils.konfig.store.storage.KeyValueOptions
import com.davils.konfig.store.storage.KeyValueRead
import com.davils.konfig.store.storage.KeyValueStore
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceChange
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.store.storage.StorageFailure
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlin.time.Duration

private const val ATTEMPTS: Int = 3

internal class KeyValueStorage(private val store: KeyValueStore, private val options: KeyValueOptions) : ConfigStorage {
    private val layout: KeyLayout = KeyLayout(options.prefix, options.clock)
    private val valueLength: Int = minOf(a = options.maxValueLength, b = store.maxValueLength)
    private val leaves: TextLeaves = TextLeaves(valueLength)
    private val generations: Generations = Generations(
        store = store,
        layout = layout,
        options = options,
        valueLength = valueLength,
    )

    override val kind: String get() = store.kind

    override val isReadOnly: Boolean = false

    override suspend fun read(resource: Resource, maxSize: Long): ResourceRead {
        repeat(ATTEMPTS) {
            val outcome = readOnce(resource, maxSize)
            if (outcome is Reading.Done) return outcome.read
        }
        return ResourceRead.Failed(StorageFailure.Unavailable)
    }

    override suspend fun write(
        resource: Resource,
        text: String,
        ifUnchanged: ResourceStamp?,
        isPrivate: Boolean,
    ): ResourceWrite = guarded(resource, ifUnchanged) { head -> replaced(resource, source = text, old = head) }

    override suspend fun delete(resource: Resource, ifUnchanged: ResourceStamp?): ResourceWrite =
        guarded(resource, ifUnchanged) { head -> deleted(resource, head) }

    override suspend fun list(area: ResourceArea, directory: String): ResourceListing =
        when (val listing = store.keys()) {
            is KeyValueListing.Listed -> listed(area, directory, listing.keys)
            is KeyValueListing.Failed -> ResourceListing.Failed(listing.failure)
        }

    override suspend fun lock(resource: Resource, timeout: Duration): ResourceLocking =
        store.lock(layout.baseOf(resource), timeout)

    override fun canonicalOf(resource: Resource, text: String): String =
        leaves.canonical(text, isRaw = resource.area == ResourceArea.State).text

    override fun watch(): Flow<ResourceChange> = store.changes().mapNotNull(::changeOf)

    override fun toString(): String = "KeyValueStorage(${store.kind}, prefix=${options.prefix})"

    private suspend fun readOnce(resource: Resource, maxSize: Long): Reading = when (val found = headOf(resource)) {
        is Attempt.Ok -> {
            found.value?.let { head -> generationRead(resource, head, maxSize) }
                ?: Reading.Done(ResourceRead.Absent)
        }

        is Attempt.Refused -> {
            Reading.Done(ResourceRead.Failed(found.failure))
        }
    }

    private suspend fun generationRead(resource: Resource, head: GenerationHead, maxSize: Long): Reading =
        when (val suffixes = generations.suffixesOf(resource, head.own)) {
            is Attempt.Ok -> {
                suffixes.value?.let { found ->
                    leavesRead(resource = resource, head = head, suffixes = found, maxSize = maxSize)
                } ?: Reading.Retry
            }

            is Attempt.Refused -> {
                Reading.Done(ResourceRead.Failed(suffixes.failure))
            }
        }

    private suspend fun leavesRead(
        resource: Resource,
        head: GenerationHead,
        suffixes: List<String>,
        maxSize: Long,
    ): Reading {
        val prefix = layout.generationPrefixOf(resource, head.generation)
        val values = suffixes.map { suffix -> store.get(prefix + suffix) }
        val failure = values.filterIsInstance<KeyValueRead.Failed>().firstOrNull()
        val isMissing = values.any { value -> value == KeyValueRead.Absent }
        val read = suffixes.zip(values).mapNotNull { [suffix, value] ->
            when (value) {
                is KeyValueRead.Value -> Leaf(layout.tokensOf(suffix), value.value)
                KeyValueRead.Absent, is KeyValueRead.Failed -> null
            }
        }
        val failed = failure?.let { found -> Reading.Done(ResourceRead.Failed(found.failure)) }
        return failed ?: Reading.Retry.takeIf { isMissing } ?: Reading.Done(textOf(head, read, maxSize))
    }

    private fun textOf(head: GenerationHead, read: List<Leaf>, maxSize: Long): ResourceRead {
        val text = leaves.decoded(head.isRaw, read) ?: return ResourceRead.Failed(StorageFailure.Corrupt)
        val size = text.encodeToByteArray().size.toLong()
        val present = ResourceRead.Present(text, ResourceStamp.of(text))
        return ResourceRead.TooLarge(size).takeIf { size > maxSize } ?: present
    }

    private suspend fun guarded(
        resource: Resource,
        ifUnchanged: ResourceStamp?,
        block: suspend (GenerationHead?) -> ResourceWrite,
    ): ResourceWrite = when (val found = headOf(resource)) {
        is Attempt.Ok -> {
            val current = found.value?.stamp ?: ResourceStamp.ABSENT
            val isCurrent = ifUnchanged == null || ifUnchanged == current || isReadAs(resource, ifUnchanged)
            ResourceWrite.Conflict.takeUnless { isCurrent } ?: block(found.value)
        }

        is Attempt.Refused -> {
            ResourceWrite.Failed(found.failure)
        }
    }

    private suspend fun isReadAs(resource: Resource, stamp: ResourceStamp): Boolean {
        val read = read(resource, StoreLimits.HARD_RESOURCE_SIZE) as? ResourceRead.Present
        return read?.stamp == stamp
    }

    private suspend fun replaced(resource: Resource, source: String, old: GenerationHead?): ResourceWrite {
        val (encoded, text) = leaves.canonical(source, isRaw = resource.area == ResourceArea.State)
        val generation = layout.generation()
        val [entries, indexCount] = generations.entriesOf(resource, generation, encoded)
        val [kept, expired] = generations.retirementOf(old)
        val head = GenerationHead(
            generation = generation,
            count = encoded.leaves.size,
            stamp = ResourceStamp.of(text),
            isRaw = encoded.isRaw,
            indexCount = indexCount,
            retired = kept,
        )
        return switched(resource = resource, entries = entries, head = head, expired = expired)
    }

    private suspend fun switched(
        resource: Resource,
        entries: List<Pair<String, String>>,
        head: GenerationHead,
        expired: List<Retired>,
    ): ResourceWrite {
        val refusal = refusalOf(entries)
        val failure = refusal ?: entriesWritten(entries) ?: store.set(key = layout.headOf(resource), value = head.text)
        if (failure != null) {
            if (refusal == null) entries.forEach { [key, _] -> store.remove(key) }
            return ResourceWrite.Failed(failure)
        }
        expired.forEach { generation -> generations.removed(resource, generation) }
        generations.swept()
        return ResourceWrite.Written
    }

    private suspend fun deleted(resource: Resource, old: GenerationHead?): ResourceWrite {
        val failure = old?.let { store.remove(layout.headOf(resource)) }
        if (failure != null) return ResourceWrite.Failed(failure)
        val retired = old?.let { found -> found.retired + found.own }.orEmpty()
        retired.forEach { generation -> generations.removed(resource, generation) }
        return ResourceWrite.Written
    }

    private fun listed(area: ResourceArea, directory: String, keys: List<String>): ResourceListing {
        val resources = keys.mapNotNull { key -> layout.resourceOf(key, area) }
        val inDirectory = resources.filter { resource -> resource.directory == directory && resource.scheme == null }
        val names = inDirectory.map(Resource::fileName)
        val tooMany = ResourceListing.Failed(StorageFailure.TooMany)
        return tooMany.takeIf { names.size > StoreLimits.MAX_LISTED_RESOURCES } ?: ResourceListing.Listed(names)
    }

    private fun refusalOf(entries: List<Pair<String, String>>): StorageFailure? {
        val isTooMany = entries.size > options.maxKeys
        val isTooLarge = entries.any { [key, value] -> key.length > store.maxKeyLength || value.length > valueLength }
        return StorageFailure.TooMany.takeIf { isTooMany } ?: StorageFailure.TooLarge.takeIf { isTooLarge }
    }

    private suspend fun entriesWritten(entries: List<Pair<String, String>>): StorageFailure? =
        entries.firstNotNullOfOrNull { [key, value] -> store.set(key, value) }

    private suspend fun headOf(resource: Resource): Attempt<GenerationHead?> =
        when (val read = store.get(layout.headOf(resource))) {
            is KeyValueRead.Value -> {
                GenerationHead.parse(read.value)?.let { head -> Attempt.Ok(head) }
                    ?: Attempt.Refused(resource, StorageFailure.Corrupt)
            }

            KeyValueRead.Absent -> {
                Attempt.Ok(null)
            }

            is KeyValueRead.Failed -> {
                Attempt.Refused(resource, read.failure)
            }
        }

    private fun changeOf(change: KeyValueChange): ResourceChange? = when (change) {
        is KeyValueChange.Changed -> layout.resourceOf(change.key, ResourceArea.Config)?.let(ResourceChange::Changed)
        KeyValueChange.Resynchronized -> ResourceChange.Resynchronized
    }

    private sealed interface Reading {
        data class Done(val read: ResourceRead) : Reading

        object Retry : Reading
    }
}
