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

package com.davils.konfig.store.fixture

import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceChange
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

internal class FaultyStorage(private val storage: ConfigStorage) : ConfigStorage by storage {
    var reads: (Resource) -> ResourceRead? = { null }

    var writes: (Resource) -> ResourceWrite? = { null }

    var deletes: (Resource) -> ResourceWrite? = { null }

    var listings: (ResourceArea, String) -> ResourceListing? = { _, _ -> null }

    var locks: (Resource) -> ResourceLocking? = { null }

    var isForcedReadOnly: Boolean? = null

    var changes: Flow<ResourceChange>? = null

    override val isReadOnly: Boolean get() = isForcedReadOnly ?: storage.isReadOnly

    override fun watch(): Flow<ResourceChange> = changes ?: storage.watch()

    override suspend fun read(resource: Resource, maxSize: Long): ResourceRead =
        reads(resource) ?: storage.read(resource, maxSize)

    override suspend fun write(
        resource: Resource,
        text: String,
        ifUnchanged: ResourceStamp?,
        isPrivate: Boolean,
    ): ResourceWrite = writes(
        resource,
    ) ?: storage.write(resource = resource, text = text, ifUnchanged = ifUnchanged, isPrivate = isPrivate)

    override suspend fun delete(resource: Resource, ifUnchanged: ResourceStamp?): ResourceWrite =
        deletes(resource) ?: storage.delete(resource, ifUnchanged)

    override suspend fun list(area: ResourceArea, directory: String): ResourceListing =
        listings(area, directory) ?: storage.list(area, directory)

    override suspend fun lock(resource: Resource, timeout: Duration): ResourceLocking =
        locks(resource) ?: storage.lock(resource, timeout)
}
