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
 * A change of a [KeyValueStore] that another writer made, such as another tab of the browser.
 *
 * @since 1.0.0
 */
public sealed interface KeyValueChange {
    /**
     * The value of [key] changed or was removed.
     *
     * @property key the key.
     * @since 1.0.0
     */
    public class Changed(public val key: String) : KeyValueChange {
        private val facts: List<Any> get() = listOf(key)

        override fun equals(other: Any?): Boolean = other is Changed && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Changed($key)"
    }

    /**
     * Any key may have changed; whoever watches reads again.
     *
     * @since 1.0.0
     */
    public object Resynchronized : KeyValueChange {
        override fun toString(): String = "Resynchronized"
    }
}
