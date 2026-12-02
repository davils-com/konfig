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

package com.davils.konfig.store.storage

import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/**
 * A store of text values by key, such as Web Storage, that [keyValueStorage] keeps configurations in.
 *
 * A key handed to the store holds only ASCII letters, digits and the characters `.`, `-`, `_`, `$` and `:`, and is at
 * most [maxKeyLength] characters long; a value is at most [maxValueLength] characters long. Every single [set] and
 * [remove] must be atomic; a store needs no transactions, as [keyValueStorage] makes the change of several keys
 * atomic itself. Every function returns its failure instead of throwing.
 *
 * @since 1.0.0
 */
public interface KeyValueStore {
    /**
     * A short lower-case name of the kind of store, such as `web-storage`, shown in meters.
     *
     * @since 1.0.0
     */
    public val kind: String

    /**
     * The longest key the store takes.
     *
     * @since 1.0.0
     */
    public val maxKeyLength: Int

    /**
     * The longest value the store takes.
     *
     * @since 1.0.0
     */
    public val maxValueLength: Int

    /**
     * Reads the value of [key].
     *
     * @param key the key.
     * @return the value, or why there is none.
     * @since 1.0.0
     */
    public suspend fun get(key: String): KeyValueRead

    /**
     * Sets the value of [key] to [value].
     *
     * @param key the key.
     * @param value the value.
     * @return `null`, or why it was not set, such as [StorageFailure.QuotaExceeded].
     * @since 1.0.0
     */
    public suspend fun set(key: String, value: String): StorageFailure?

    /**
     * Removes [key]; removing a missing key succeeds.
     *
     * @param key the key.
     * @return `null`, or why it was not removed.
     * @since 1.0.0
     */
    public suspend fun remove(key: String): StorageFailure?

    /**
     * Lists every key of the store.
     *
     * @return the keys, or why they cannot be listed.
     * @since 1.0.0
     */
    public suspend fun keys(): KeyValueListing

    /**
     * Takes the exclusive lock [name], shared with every other user of the same store, waiting at most [timeout].
     *
     * @param name the name of the lock.
     * @param timeout how long to wait.
     * @return the lock, or [StorageFailure.Locked] after the timeout.
     * @since 1.0.0
     */
    public suspend fun lock(name: String, timeout: Duration): ResourceLocking

    /**
     * Returns the changes other writers make; an empty flow if the store cannot tell. The changes of own writes may
     * be reported or omitted, such as by Web Storage, which reports only those of other tabs.
     *
     * @return the changes.
     * @since 1.0.0
     */
    public fun changes(): Flow<KeyValueChange>
}
