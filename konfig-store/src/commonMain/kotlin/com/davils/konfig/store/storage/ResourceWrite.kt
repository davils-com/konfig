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
 * The result of [ConfigStorage.write] and [ConfigStorage.delete].
 *
 * @since 1.0.0
 */
public sealed interface ResourceWrite {
    /**
     * The resource holds the new text, or is gone.
     *
     * @since 1.0.0
     */
    public object Written : ResourceWrite {
        override fun toString(): String = "Written"
    }

    /**
     * The resource no longer had the stamp the write expected; nothing was written.
     *
     * @since 1.0.0
     */
    public object Conflict : ResourceWrite {
        override fun toString(): String = "Conflict"
    }

    /**
     * The write failed; the resource holds its old text.
     *
     * @property failure why.
     * @since 1.0.0
     */
    public class Failed(public val failure: StorageFailure) : ResourceWrite {
        private val facts: List<Any> get() = listOf(failure)

        override fun equals(other: Any?): Boolean = other is Failed && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Failed($failure)"
    }
}
