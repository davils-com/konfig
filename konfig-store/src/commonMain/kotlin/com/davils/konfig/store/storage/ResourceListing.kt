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

package com.davils.konfig.store.storage

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * The result of [ConfigStorage.list].
 *
 * @since 1.0.0
 */
public sealed interface ResourceListing {
    /**
     * The names of the resources directly in the directory, sorted.
     *
     * @since 1.0.0
     */
    public class Listed(names: List<String>) : ResourceListing {
        /**
         * The names, without the directory, such as `alpha.yaml`.
         *
         * @since 1.0.0
         */
        public val names: List<String> = names.sorted().immutableList()

        override fun equals(other: Any?): Boolean = other is Listed && names == other.names

        override fun hashCode(): Int = names.hashCode()

        override fun toString(): String = "Listed(${names.size})"
    }

    /**
     * The listing failed.
     *
     * @property failure why.
     * @since 1.0.0
     */
    public class Failed(public val failure: StorageFailure) : ResourceListing {
        private val facts: List<Any> get() = listOf(failure)

        override fun equals(other: Any?): Boolean = other is Failed && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Failed($failure)"
    }
}
