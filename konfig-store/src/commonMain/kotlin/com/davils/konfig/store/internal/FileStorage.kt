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

import com.davils.katalog.core.FileEntry
import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.event.FileEvent
import com.davils.katalog.core.file.FileAttributes
import com.davils.katalog.core.file.FileFailure
import com.davils.katalog.core.file.FilePermissions
import com.davils.katalog.core.file.FileResult
import com.davils.katalog.core.file.ModificationStamp
import com.davils.katalog.core.file.WriteMode
import com.davils.katalog.core.limit.FileSystemLimits
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.readBytes
import com.davils.katalog.core.write
import com.davils.katalog.core.writeText
import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceChange
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.store.storage.StorageFailure
import com.davils.kore.core.concurrency.OnceFlag
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.transform
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val LOCKS: String = "locks"
private const val LOCK_EXTENSION: String = ".lock"
private const val LOCK_NAME_LENGTH: Int = 32
private val WATCH_RETRY: Duration = 30.seconds

internal class FileStorage(
    private val fileSystem: FileSystem,
    private val root: Path,
    private val state: Path,
    private val shared: List<Path> = emptyList(),
) : ConfigStorage {
    private val protection: OnceFlag = OnceFlag()

    override val kind: String = "files"

    override val isReadOnly: Boolean
        get() = listOf(root, state).any { path -> fileSystem.mount(path.scheme)?.isReadOnly == true }

    override suspend fun read(resource: Resource, maxSize: Long): ResourceRead {
        val path = pathOf(resource)
        return when (val found = fileSystem.stat(path)) {
            is FileResult.Success -> sized(path = path, attributes = found.value, maxSize = maxSize)
            is FileResult.Failure -> absentOrFailed(found.failure)
        }
    }

    override suspend fun write(
        resource: Resource,
        text: String,
        ifUnchanged: ResourceStamp?,
        isPrivate: Boolean,
    ): ResourceWrite {
        val path = pathOf(resource)
        return when (val expected = expectedOf(resource, path, ifUnchanged)) {
            is Expected.Matching -> {
                if (isPrivate && resource.area == ResourceArea.State) protect()
                val mode = WriteMode.CreateNew.takeIf { ifUnchanged == ResourceStamp.ABSENT } ?: WriteMode.Replace
                writeOf(fileSystem.writeText(path = path, text = text, mode = mode, ifUnchanged = expected.stamp))
            }

            Expected.Conflicting -> {
                ResourceWrite.Conflict
            }

            is Expected.Failing -> {
                ResourceWrite.Failed(expected.failure)
            }
        }
    }

    override suspend fun delete(resource: Resource, ifUnchanged: ResourceStamp?): ResourceWrite {
        val path = pathOf(resource)
        return when (val expected = expectedOf(resource, path, ifUnchanged)) {
            is Expected.Matching -> deletedOf(fileSystem.delete(path))
            Expected.Conflicting -> ResourceWrite.Conflict
            is Expected.Failing -> ResourceWrite.Failed(expected.failure)
        }
    }

    override suspend fun list(area: ResourceArea, directory: String): ResourceListing {
        val base = baseOf(area)
        val path = base.takeIf { directory.isEmpty() }
            ?: directory.takeIf(ResourceNames::isPath)?.let(base::resolve)
            ?: return ResourceListing.Failed(StorageFailure.AccessDenied)
        return when (val listed = fileSystem.list(path)) {
            is FileResult.Success -> namesOf(listed.value.filter(FileEntry::isFile).mapNotNull(FileEntry::name))
            is FileResult.Failure -> listingFailureOf(listed.failure)
        }
    }

    override suspend fun lock(resource: Resource, timeout: Duration): ResourceLocking {
        val name = Sha256.hex(resource.toString().encodeToByteArray()).take(LOCK_NAME_LENGTH)
        val path = state.resolve("$LOCKS/$name$LOCK_EXTENSION")
        fileSystem.write(path = path, bytes = ByteString(), mode = WriteMode.CreateNew)
        val bounded = minOf(a = timeout, b = FileSystemLimits.HARD_TIMEOUT)
        return when (val locked = fileSystem.lock(path = path, timeout = bounded)) {
            is FileResult.Success -> {
                val once = OnceFlag()
                ResourceLocking.Locked { if (once.trySet()) locked.value.release() }
            }

            is FileResult.Failure -> {
                ResourceLocking.Failed(FileFailures.of(locked.failure))
            }
        }
    }

    override fun watch(): Flow<ResourceChange> = (shared.map(::followed) + watched(root)).merge()

    override fun toString(): String = "FileStorage($root, state=$state)"

    private fun followed(directory: Path): Flow<ResourceChange> = flow {
        while (true) {
            emitAll(watched(directory))
            delay(WATCH_RETRY)
            emit(ResourceChange.Resynchronized)
        }
    }

    private fun watched(directory: Path): Flow<ResourceChange> = flow {
        val watched = fileSystem.watch(directory, isRecursive = true) as? FileResult.Success
        val batches = watched?.value
        val changes = batches?.transform { batch ->
            val found = batch.events.flatMap(::changesOf)
            found.forEach { change -> emit(change) }
        }
        if (changes != null) emitAll(changes)
    }

    private suspend fun sized(path: Path, attributes: FileAttributes, maxSize: Long): ResourceRead {
        val refusal = ResourceRead.Failed(StorageFailure.Unsupported).takeUnless { attributes.isFile }
            ?: ResourceRead.TooLarge(attributes.size).takeIf { attributes.size > maxSize }
        return refusal ?: when (val read = fileSystem.readBytes(path = path, length = maxSize + 1L)) {
            is FileResult.Success -> textOf(read.value, maxSize)
            is FileResult.Failure -> absentOrFailed(read.failure)
        }
    }

    private fun textOf(bytes: ByteString, maxSize: Long): ResourceRead {
        if (bytes.size > maxSize) return ResourceRead.TooLarge(bytes.size.toLong())
        val text = bytes.toByteArray().decodeToString()
        return ResourceRead.Present(text, ResourceStamp.of(text))
    }

    private fun absentOrFailed(failure: FileFailure): ResourceRead =
        ResourceRead.Absent.takeIf { failure == FileFailure.NotFound } ?: ResourceRead.Failed(FileFailures.of(failure))

    private suspend fun expectedOf(resource: Resource, path: Path, ifUnchanged: ResourceStamp?): Expected {
        if (ifUnchanged == null) return Expected.Matching(null)
        return when (val read = read(resource, StoreLimits.HARD_RESOURCE_SIZE)) {
            is ResourceRead.Present -> matching(path = path, current = read.stamp, expected = ifUnchanged)
            ResourceRead.Absent -> matching(path = path, current = ResourceStamp.ABSENT, expected = ifUnchanged)
            is ResourceRead.TooLarge -> Expected.Conflicting
            is ResourceRead.Failed -> Expected.Failing(read.failure)
        }
    }

    private suspend fun matching(path: Path, current: ResourceStamp, expected: ResourceStamp): Expected {
        if (current != expected) return Expected.Conflicting
        val entry = fileSystem.entry(path) as? FileResult.Success
        return Expected.Matching(entry?.run { value.modificationStamp })
    }

    private fun deletedOf(deleted: FileResult<Unit>): ResourceWrite {
        val failure = when (deleted) {
            is FileResult.Success -> return ResourceWrite.Written
            is FileResult.Failure -> deleted.failure
        }
        val failed = ResourceWrite.Failed(FileFailures.of(failure))
        return ResourceWrite.Written.takeIf { failure == FileFailure.NotFound } ?: failed
    }

    private fun writeOf(written: FileResult<*>): ResourceWrite {
        val failure = when (written) {
            is FileResult.Success -> return ResourceWrite.Written
            is FileResult.Failure -> written.failure
        }
        val failed = ResourceWrite.Failed(FileFailures.of(failure))
        return ResourceWrite.Conflict.takeIf { FileFailures.isConflict(failure) } ?: failed
    }

    private fun listingFailureOf(failure: FileFailure): ResourceListing {
        val failed = ResourceListing.Failed(FileFailures.of(failure))
        return ResourceListing.Listed(emptyList()).takeIf { failure == FileFailure.NotFound } ?: failed
    }

    private suspend fun protect() {
        if (!protection.trySet()) return
        fileSystem.createDirectory(state)
        fileSystem.setPermissions(state, FilePermissions.OWNER_ONLY_DIRECTORY)
    }

    private fun namesOf(names: List<String>): ResourceListing {
        if (names.size > StoreLimits.MAX_LISTED_RESOURCES) return ResourceListing.Failed(StorageFailure.TooMany)
        return ResourceListing.Listed(names.filter(ResourceNames::isSegment))
    }

    private fun pathOf(resource: Resource): Path {
        if (resource.scheme != null) return Path.parse(resource.name)
        return baseOf(resource.area).resolve(resource.path)
    }

    private fun baseOf(area: ResourceArea): Path = root.takeIf { area == ResourceArea.Config } ?: state

    private fun changesOf(event: FileEvent): List<ResourceChange> {
        val target = when (event) {
            is FileEvent.Moved -> event.target

            is FileEvent.Created,
            is FileEvent.Deleted,
            is FileEvent.ContentChanged,
            is FileEvent.AttributesChanged,
            is FileEvent.Resynchronized,
            -> null
        }
        val moved = target?.let(::changeOf)
        val changes = listOfNotNull(changeOf(event.path), moved)
        return listOf(ResourceChange.Resynchronized).takeIf { event is FileEvent.Resynchronized } ?: changes
    }

    private fun changeOf(path: Path): ResourceChange? {
        val name = path.relativeTo(root)?.toString() ?: path.toString()
        return Resource.parseOrNull(ResourceArea.Config, name)?.let(ResourceChange::Changed)
    }

    private sealed interface Expected {
        class Matching(val stamp: ModificationStamp?) : Expected

        object Conflicting : Expected

        class Failing(val failure: StorageFailure) : Expected
    }
}
