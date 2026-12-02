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

package com.davils.konfig.testing.fixture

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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.time.Duration

private val FAILURE: StorageFailure = StorageFailure.Unavailable

internal class DeadStorage : ConfigStorage {
    override val kind: String = "dead"

    override val isReadOnly: Boolean = false

    override suspend fun read(resource: Resource, maxSize: Long): ResourceRead = ResourceRead.Failed(FAILURE)

    override suspend fun write(
        resource: Resource,
        text: String,
        ifUnchanged: ResourceStamp?,
        isPrivate: Boolean,
    ): ResourceWrite = ResourceWrite.Failed(FAILURE)

    override suspend fun delete(resource: Resource, ifUnchanged: ResourceStamp?): ResourceWrite =
        ResourceWrite.Failed(FAILURE)

    override suspend fun list(area: ResourceArea, directory: String): ResourceListing = ResourceListing.Failed(FAILURE)

    override suspend fun lock(resource: Resource, timeout: Duration): ResourceLocking = ResourceLocking.Failed(FAILURE)

    override fun watch(): Flow<ResourceChange> = emptyFlow()
}
