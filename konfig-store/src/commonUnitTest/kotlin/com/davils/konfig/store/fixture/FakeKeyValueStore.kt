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

import com.davils.konfig.store.storage.KeyValueChange
import com.davils.konfig.store.storage.KeyValueListing
import com.davils.konfig.store.storage.KeyValueRead
import com.davils.konfig.store.storage.KeyValueStore
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.StorageFailure
import com.davils.kore.core.concurrency.OnceFlag
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

private const val BUFFER: Int = 256

internal class FakeKeyValueStore(
    override val maxKeyLength: Int = 192,
    override val maxValueLength: Int = 65_536,
) : KeyValueStore {
    private val locks: MutableMap<String, Mutex> = mutableMapOf()
    private val events: MutableSharedFlow<KeyValueChange> = MutableSharedFlow(
        extraBufferCapacity = BUFFER,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    val values: MutableMap<String, String> = linkedMapOf()

    var mutations: Int = 0

    var listings: Int = 0

    var failAfter: Int? = null

    var crashAfter: Int? = null

    var failure: StorageFailure = StorageFailure.QuotaExceeded

    var readFailure: StorageFailure? = null

    var removeFailure: StorageFailure? = null

    var listFailure: StorageFailure? = null

    var beforeMutation: suspend () -> Unit = {}

    var getOverride: (String) -> KeyValueRead? = { null }

    override val kind: String = "fake"

    override suspend fun get(key: String): KeyValueRead {
        val failed = readFailure?.let(KeyValueRead::Failed) ?: getOverride(key)
        return failed ?: values[key]?.let(KeyValueRead::Value) ?: KeyValueRead.Absent
    }

    override suspend fun set(key: String, value: String): StorageFailure? = mutated(
        isFailing = true,
    ) { values[key] = value }

    override suspend fun remove(key: String): StorageFailure? =
        removeFailure ?: mutated(isFailing = false) { values.remove(key) }

    override suspend fun keys(): KeyValueListing {
        listings += 1
        return listFailure?.let(KeyValueListing::Failed) ?: KeyValueListing.Listed(values.keys.toList())
    }

    override suspend fun lock(name: String, timeout: Duration): ResourceLocking {
        val mutex = locks.getOrPut(name) { Mutex() }
        val isLocked = mutex.tryLock() || withTimeoutOrNull(timeout) { mutex.lock() } != null
        if (!isLocked) return ResourceLocking.Failed(StorageFailure.Locked)
        val once = OnceFlag()
        return ResourceLocking.Locked { if (once.trySet()) mutex.unlock() }
    }

    override fun changes(): Flow<KeyValueChange> = events

    fun emit(change: KeyValueChange) {
        events.tryEmit(change)
    }

    private suspend fun mutated(isFailing: Boolean, change: () -> Unit): StorageFailure? {
        beforeMutation()
        val count = mutations
        check(crashAfter?.let { limit -> count < limit } != false) { CRASH }
        val isRefused = isFailing && failAfter?.let { limit -> count >= limit } == true
        if (isRefused) return failure
        mutations += 1
        change()
        return null
    }

    companion object {
        const val CRASH: String = "The process crashed"
    }
}
