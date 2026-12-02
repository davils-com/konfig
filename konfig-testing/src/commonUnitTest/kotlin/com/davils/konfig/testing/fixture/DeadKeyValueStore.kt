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

import com.davils.konfig.store.storage.KeyValueChange
import com.davils.konfig.store.storage.KeyValueListing
import com.davils.konfig.store.storage.KeyValueRead
import com.davils.konfig.store.storage.KeyValueStore
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.StorageFailure
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.time.Duration

private val FAILURE: StorageFailure = StorageFailure.Unavailable

internal class DeadKeyValueStore : KeyValueStore {
    override val kind: String = "dead"

    override val maxKeyLength: Int = 256

    override val maxValueLength: Int = 1_024

    override suspend fun get(key: String): KeyValueRead = KeyValueRead.Failed(FAILURE)

    override suspend fun set(key: String, value: String): StorageFailure = FAILURE

    override suspend fun remove(key: String): StorageFailure = FAILURE

    override suspend fun keys(): KeyValueListing = KeyValueListing.Failed(FAILURE)

    override suspend fun lock(name: String, timeout: Duration): ResourceLocking = ResourceLocking.Failed(FAILURE)

    override fun changes(): Flow<KeyValueChange> = emptyFlow()
}
