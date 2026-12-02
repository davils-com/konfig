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

import com.davils.katalog.web.WebLimits
import com.davils.katalog.web.WebStorage
import com.davils.katalog.web.WebStorageEvent
import com.davils.katalog.web.WebStorageFailure
import com.davils.katalog.web.WebStorageResult
import com.davils.konfig.store.storage.KeyValueChange
import com.davils.konfig.store.storage.KeyValueListing
import com.davils.konfig.store.storage.KeyValueRead
import com.davils.konfig.store.storage.KeyValueStore
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.StorageFailure
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.annotation.DavilsPlatformBinding
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.time.Duration

private const val LOCK_PREFIX: String = "konfig:"

@DavilsPlatformBinding
internal class WebStorageValues(private val storage: WebStorage) : KeyValueStore {
    private val locks: NamedLocks = webLocks() ?: LocalLocks()

    override val kind: String = "web-storage"

    override val maxKeyLength: Int = WebLimits.MAX_KEY_LENGTH

    override val maxValueLength: Int = storage.configuration.maxValueLength

    override suspend fun get(key: String): KeyValueRead = when (val read = storage.get(key)) {
        is WebStorageResult.Success -> read.value?.let(KeyValueRead::Value) ?: KeyValueRead.Absent
        is WebStorageResult.Failure -> KeyValueRead.Failed(failureOf(read.failure))
    }

    override suspend fun set(key: String, value: String): StorageFailure? {
        val failure = storage.set(key = key, value = value).failureOrNull()
        return failure?.let(::failureOf)
    }

    override suspend fun remove(key: String): StorageFailure? {
        val failure = storage.remove(key).failureOrNull()
        return failure?.let(::failureOf)
    }

    override suspend fun keys(): KeyValueListing = when (val keys = storage.keys()) {
        is WebStorageResult.Success -> KeyValueListing.Listed(keys.value)
        is WebStorageResult.Failure -> KeyValueListing.Failed(failureOf(keys.failure))
    }

    override suspend fun lock(name: String, timeout: Duration): ResourceLocking =
        locks.lock(LOCK_PREFIX + storage.configuration.prefix + name, timeout)

    override fun changes(): Flow<KeyValueChange> = storage.changes.map { event ->
        when (event) {
            is WebStorageEvent.Written -> KeyValueChange.Changed(event.key)
            is WebStorageEvent.Removed -> KeyValueChange.Changed(event.key)
            WebStorageEvent.Resynchronize -> KeyValueChange.Resynchronized
        }
    }

    override fun toString(): String = "WebStorageValues($storage)"

    private fun failureOf(failure: WebStorageFailure): StorageFailure = when (failure) {
        WebStorageFailure.Unavailable -> StorageFailure.Unavailable
        WebStorageFailure.QuotaExceeded -> StorageFailure.QuotaExceeded
        WebStorageFailure.Refused -> StorageFailure.AccessDenied
        WebStorageFailure.InvalidKey -> StorageFailure.Failed
        WebStorageFailure.ValueTooLong -> StorageFailure.TooLarge
        WebStorageFailure.TooManyKeys -> StorageFailure.TooMany
        WebStorageFailure.TooManyEntries -> StorageFailure.TooMany
    }
}
