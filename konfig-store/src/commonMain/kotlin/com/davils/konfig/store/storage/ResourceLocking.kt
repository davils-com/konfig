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

/**
 * The result of [ConfigStorage.lock].
 *
 * @since 1.0.0
 */
public sealed interface ResourceLocking {
    /**
     * The lock is held.
     *
     * @property lock the lock, which the caller releases.
     * @since 1.0.0
     */
    public class Locked(public val lock: ResourceLock) : ResourceLocking {
        private val facts: List<Any> get() = listOf(lock)

        override fun equals(other: Any?): Boolean = other is Locked && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Locked"
    }

    /**
     * The lock was not granted; [StorageFailure.Locked] after the timeout.
     *
     * @property failure why.
     * @since 1.0.0
     */
    public class Failed(public val failure: StorageFailure) : ResourceLocking {
        private val facts: List<Any> get() = listOf(failure)

        override fun equals(other: Any?): Boolean = other is Failed && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Failed($failure)"
    }
}
