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

package com.davils.konfig.testing.storage

import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.storage.KeyValueChange
import com.davils.konfig.store.storage.KeyValueListing
import com.davils.konfig.store.storage.KeyValueRead
import com.davils.konfig.store.storage.KeyValueStore
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.testing.TestingLimits
import com.davils.konfig.testing.internal.NamedMutexes
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.concurrency.Guard
import com.davils.kore.core.concurrency.guard
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlin.time.Duration

private const val CHANGE_BUFFER: Int = 256
private const val SYMBOLS: String = ".-_$:"

/**
 * A [KeyValueStore] in memory, the fake of Web Storage and of other key-value stores, for tests of
 * [com.davils.konfig.store.storage.keyValueStorage] and of applications that keep their configuration in
 * one.
 *
 * It is strict where a real store would fail: a key outside the alphabet of [KeyValueStore] is refused as
 * [StorageFailure.Unsupported], a key longer than [maxKeyLength] or a value longer than [maxValueLength] as
 * [StorageFailure.TooLarge] and a new key beyond [maxEntries] as [StorageFailure.QuotaExceeded]. [changes] reports
 * every set and remove, its own included, as a store shared by several writers reports them to each of them; a
 * subscriber that falls more than 256 changes behind misses the oldest. Its locks are exclusive among the users of
 * this instance. It is safe to use from several coroutines at once, and its `toString` shows no key and no value.
 *
 * @property maxKeyLength the longest key it takes.
 * @property maxValueLength the longest value it takes.
 * @property maxEntries the most keys it holds, at most [TestingLimits.MAX_MEMORY_ENTRIES].
 * @throws IllegalArgumentException if a limit is below 1 or [maxEntries] exceeds [TestingLimits.MAX_MEMORY_ENTRIES].
 * @since 1.0.0
 */
public class MemoryKeyValueStore(
    override val maxKeyLength: Int = DEFAULT_MAX_KEY_LENGTH,
    override val maxValueLength: Int = StoreLimits.MAX_VALUE_LENGTH,
    public val maxEntries: Int = TestingLimits.MAX_MEMORY_ENTRIES,
) : KeyValueStore {
    init {
        require(maxKeyLength >= 1 && maxValueLength >= 1) { "The limits of a key-value store must be positive" }
        require(maxEntries in 1..TestingLimits.MAX_MEMORY_ENTRIES) {
            "A key-value store in memory holds between 1 and ${TestingLimits.MAX_MEMORY_ENTRIES} entries"
        }
    }

    private val guard: Guard = guard()
    private val values: MutableMap<String, String> = mutableMapOf()
    private val locks: NamedMutexes = NamedMutexes()
    private val events: MutableSharedFlow<KeyValueChange> = MutableSharedFlow(
        extraBufferCapacity = CHANGE_BUFFER,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /**
     * Always `memory`.
     *
     * @since 1.0.0
     */
    override val kind: String = "memory"

    /**
     * How many keys it holds.
     *
     * @since 1.0.0
     */
    public val size: Int get() = guard.locked { values.size }

    /**
     * Reads the value of [key].
     *
     * @param key the key.
     * @return the value, or [KeyValueRead.Absent].
     * @since 1.0.0
     */
    override suspend fun get(key: String): KeyValueRead {
        val value = guard.locked { values[key] } ?: return KeyValueRead.Absent
        return KeyValueRead.Value(value)
    }

    /**
     * Sets [key] to [value] and reports the change.
     *
     * @param key the key.
     * @param value the value.
     * @return `null`, or why it was refused.
     * @since 1.0.0
     */
    override suspend fun set(key: String, value: String): StorageFailure? {
        val refusal = refusalOf(key) ?: StorageFailure.TooLarge.takeIf { value.length > maxValueLength }
        if (refusal != null) return refusal
        val isFull = guard.locked {
            val isRefused = key !in values && values.size >= maxEntries
            if (!isRefused) values[key] = value
            isRefused
        }
        if (!isFull) events.tryEmit(KeyValueChange.Changed(key))
        return StorageFailure.QuotaExceeded.takeIf { isFull }
    }

    /**
     * Removes [key] and reports the change; removing a missing key succeeds.
     *
     * @param key the key.
     * @return `null`, or why it was refused.
     * @since 1.0.0
     */
    override suspend fun remove(key: String): StorageFailure? {
        val refusal = refusalOf(key)
        if (refusal != null) return refusal
        guard.locked { values.remove(key) }
        events.tryEmit(KeyValueChange.Changed(key))
        return null
    }

    /**
     * Lists every key.
     *
     * @return the keys.
     * @since 1.0.0
     */
    override suspend fun keys(): KeyValueListing = KeyValueListing.Listed(guard.locked { values.keys.toList() })

    /**
     * Takes the exclusive lock [name], waiting at most [timeout].
     *
     * @param name the name of the lock.
     * @param timeout how long to wait.
     * @return the lock, or [StorageFailure.Locked] after the timeout.
     * @since 1.0.0
     */
    override suspend fun lock(name: String, timeout: Duration): ResourceLocking = locks.lock(name, timeout)

    /**
     * Returns every change, its own included.
     *
     * @return the changes.
     * @since 1.0.0
     */
    override fun changes(): Flow<KeyValueChange> = events.asSharedFlow()

    /**
     * Returns a copy of every key and its value, for assertions of a test.
     *
     * @return the entries.
     * @since 1.0.0
     */
    public fun snapshot(): Map<String, String> = guard.locked { values.toMap() }.immutableMap()

    /**
     * Reports [change] to the subscribers of [changes] as if another writer had made it, such as
     * [KeyValueChange.Resynchronized] after a gap.
     *
     * @param change the change.
     * @since 1.0.0
     */
    public fun emit(change: KeyValueChange) {
        events.tryEmit(change)
    }

    /**
     * Returns the number of entries, never a key or a value.
     *
     * @return the store.
     * @since 1.0.0
     */
    override fun toString(): String = "MemoryKeyValueStore(entries=$size)"

    private fun refusalOf(key: String): StorageFailure? {
        val isAllowed = key.isNotEmpty() && key.all { char -> char.isAsciiLetterOrDigit() || char in SYMBOLS }
        if (!isAllowed) return StorageFailure.Unsupported
        return StorageFailure.TooLarge.takeIf { key.length > maxKeyLength }
    }

    private fun Char.isAsciiLetterOrDigit(): Boolean = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'

    /**
     * Holds the defaults.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The default longest key.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_KEY_LENGTH: Int = 512
    }
}
