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

@file:OptIn(DavilsInternal::class)

package com.davils.konfig.store.internal

import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.storage.KeyValueListing
import com.davils.konfig.store.storage.KeyValueOptions
import com.davils.konfig.store.storage.KeyValueRead
import com.davils.konfig.store.storage.KeyValueStore
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.StorageFailure
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.Guard
import com.davils.kore.core.concurrency.guard

private const val LINE: String = "\n"

internal class Generations(
    private val store: KeyValueStore,
    private val layout: KeyLayout,
    private val options: KeyValueOptions,
    private val valueLength: Int,
) {
    private val sweeps: Guard = guard()
    private var sweptAt: Long? = null

    fun entriesOf(resource: Resource, generation: String, encoded: Encoded): Pair<List<Pair<String, String>>, Int> {
        val prefix = layout.generationPrefixOf(resource, generation)
        val suffixes = encoded.leaves.map(layout::suffixOf)
        val index = suffixes.joinToString(LINE).takeUnless { encoded.isRaw || suffixes.isEmpty() }
        val chunks = index?.chunked(valueLength).orEmpty()
        val indexEntries = chunks.mapIndexed { position, chunk ->
            layout.indexKeyOf(resource, generation, position) to chunk
        }
        val leafEntries = encoded.leaves.zip(suffixes) { leaf, suffix -> prefix + suffix to leaf.value }
        return leafEntries + indexEntries to indexEntries.size
    }

    suspend fun suffixesOf(resource: Resource, generation: Retired): Attempt<List<String>?> {
        if (generation.indexCount == 0) return Attempt.Ok(List(generation.count) { index -> "$index" })
        val chunks = List(generation.indexCount) { index ->
            store.get(layout.indexKeyOf(resource, generation.generation, index))
        }
        val failure = chunks.filterIsInstance<KeyValueRead.Failed>().firstOrNull()
        val values = chunks.filterIsInstance<KeyValueRead.Value>().map(KeyValueRead.Value::value)
        val index = values.joinToString("")
        val suffixes = index.split(LINE).takeIf { values.size == chunks.size }
        val isCounted = suffixes == null || suffixes.size == generation.count
        return failure?.let { found -> Attempt.Refused(resource, found.failure) }
            ?: Attempt.Refused(resource, StorageFailure.Corrupt).takeUnless { isCounted }
            ?: Attempt.Ok(suffixes)
    }

    fun retirementOf(old: GenerationHead?): Pair<List<Retired>, List<Retired>> {
        val previous = old?.let { found -> found.retired + found.own }.orEmpty()
        val oldest = layout.now() - options.grace.inWholeMilliseconds
        val young = previous.filter { generation -> layout.millisOf(generation.generation) >= oldest }
        val kept = young.takeLast(StoreLimits.MAX_RETIRED_GENERATIONS)
        return kept to previous.filterNot { generation -> generation in kept }
    }

    suspend fun removed(resource: Resource, generation: Retired) {
        val suffixes = suffixesOf(resource, generation).valueOrNull.orEmpty()
        val prefix = layout.generationPrefixOf(resource, generation.generation)
        suffixes.forEach { suffix -> store.remove(prefix + suffix) }
        repeat(
            generation.indexCount,
        ) { index -> store.remove(layout.indexKeyOf(resource, generation.generation, index)) }
    }

    suspend fun swept() {
        val now = layout.now()
        val isDue = sweeps.locked {
            val last = sweptAt
            val isDue = last == null || now - last >= options.grace.inWholeMilliseconds
            if (isDue) sweptAt = now
            isDue
        }
        if (isDue) orphansRemoved(now - options.grace.inWholeMilliseconds)
    }

    private suspend fun orphansRemoved(oldest: Long) {
        val keys = when (val listing = store.keys()) {
            is KeyValueListing.Listed -> listing.keys
            is KeyValueListing.Failed -> emptyList()
        }
        val old = keys
            .mapNotNull { key -> layout.generationKeyOf(key)?.let { found -> key to found } }
            .filter { [_, found] -> layout.millisOf(found.generation) < oldest }
        val bases = old.map { [_, found] -> found.base }.toSet()
        val referenced = bases.associateWith { base -> referencedOf(base) }
        val orphans = old.filter { [_, found] -> referenced[found.base]?.contains(found.generation) == false }
        orphans.forEach { [key, _] -> store.remove(key) }
    }

    private suspend fun referencedOf(base: String): Set<String>? = when (
        val read = store.get(
            layout.headOfBase(base),
        )
    ) {
        is KeyValueRead.Value -> {
            GenerationHead.parse(read.value)?.let { head ->
                (head.retired + head.own).map(Retired::generation).toSet()
            }
        }

        KeyValueRead.Absent -> {
            emptySet()
        }

        is KeyValueRead.Failed -> {
            null
        }
    }
}
