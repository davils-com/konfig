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
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceChange
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.store.storage.StorageFailure
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration

private const val CHANGE_BUFFER: Int = 256

internal class MemoryStorage : ConfigStorage {
    private val mutex: Mutex = Mutex()
    private val texts: MutableMap<Resource, String> = mutableMapOf()
    private val locks: LocalLocks = LocalLocks()
    private val changes: MutableSharedFlow<ResourceChange> = MutableSharedFlow(
        extraBufferCapacity = CHANGE_BUFFER,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    override val kind: String = "memory"

    override val isReadOnly: Boolean = false

    override suspend fun read(resource: Resource, maxSize: Long): ResourceRead {
        val text = mutex.withLock { texts[resource] } ?: return ResourceRead.Absent
        val size = text.encodeToByteArray().size.toLong()
        val tooLarge = ResourceRead.TooLarge(size)
        return tooLarge.takeIf { size > maxSize } ?: ResourceRead.Present(text, ResourceStamp.of(text))
    }

    override suspend fun write(
        resource: Resource,
        text: String,
        ifUnchanged: ResourceStamp?,
        isPrivate: Boolean,
    ): ResourceWrite = changed(resource, ifUnchanged) { texts[resource] = text }

    override suspend fun delete(resource: Resource, ifUnchanged: ResourceStamp?): ResourceWrite =
        changed(resource, ifUnchanged) { texts.remove(resource) }

    override suspend fun list(area: ResourceArea, directory: String): ResourceListing {
        val resources = mutex.withLock {
            texts.keys.filter { resource ->
                resource.area == area && resource.scheme == null && resource.directory == directory
            }
        }
        val names = resources.map(Resource::fileName)
        if (names.size > StoreLimits.MAX_LISTED_RESOURCES) return ResourceListing.Failed(StorageFailure.TooMany)
        return ResourceListing.Listed(names)
    }

    override suspend fun lock(resource: Resource, timeout: Duration): ResourceLocking =
        locks.lock(resource.toString(), timeout)

    override fun watch(): Flow<ResourceChange> = changes.asSharedFlow()

    override fun toString(): String = "MemoryStorage"

    private suspend fun changed(resource: Resource, ifUnchanged: ResourceStamp?, change: () -> Unit): ResourceWrite {
        val isWritten = mutex.withLock {
            val current = texts[resource]?.let(ResourceStamp::of) ?: ResourceStamp.ABSENT
            val isCurrent = ifUnchanged == null || ifUnchanged == current
            if (isCurrent) change()
            isCurrent
        }
        if (!isWritten) return ResourceWrite.Conflict
        if (resource.area == ResourceArea.Config) changes.tryEmit(ResourceChange.Changed(resource))
        return ResourceWrite.Written
    }
}
