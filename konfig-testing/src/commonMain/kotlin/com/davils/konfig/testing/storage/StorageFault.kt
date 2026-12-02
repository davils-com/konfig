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

package com.davils.konfig.testing.storage

import com.davils.konfig.store.storage.StorageFailure

/**
 * A fault of a [FaultyStorage]: the calls [at] to `at + times - 1` of [operation], counted from 1, fail with
 * [failure] without reaching the storage.
 *
 * @property operation the operation that fails.
 * @property at the first call that fails, counted from 1.
 * @property times how many calls in a row fail.
 * @property failure what they fail with.
 * @since 1.0.0
 */
public class StorageFault internal constructor(
    public val operation: StorageOperation,
    public val at: Int,
    public val times: Int,
    public val failure: StorageFailure,
) {
    private val facts: List<Any> get() = listOf(operation, at, times, failure)

    internal fun isFailing(call: Int): Boolean = call >= at && call - at < times

    /**
     * Tells whether [other] is the same fault.
     *
     * @param other the other value.
     * @return `true` if both fail the same calls of the same operation with the same failure.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is StorageFault && facts == other.facts

    /**
     * Returns a hash of the fault.
     *
     * @return the hash.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Returns the fault.
     *
     * @return the operation, the calls and the failure.
     * @since 1.0.0
     */
    override fun toString(): String = "StorageFault($operation, at=$at, times=$times, $failure)"
}
