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

package com.davils.konfig.store

import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.store.storage.StorageFailure
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * The result of [ConfigStore.open].
 *
 * @param T the type of the model.
 * @since 1.0.0
 */
public sealed interface Opening<out T> {
    /**
     * The configuration is open.
     *
     * @param T the type of the model.
     * @property config the open configuration.
     * @param warnings see [warnings].
     * @since 1.0.0
     */
    public class Opened<T> internal constructor(public val config: Config<T>, warnings: List<ConfigDiagnostic>) :
        Opening<T> {
        /**
         * What the store found but accepted, such as unknown keys under a policy that keeps them.
         *
         * @since 1.0.0
         */
        public val warnings: List<ConfigDiagnostic> = warnings.immutableList()

        override fun toString(): String = "Opened(${config.definition.id}, warnings=${warnings.size})"
    }

    /**
     * The resources hold no valid configuration, such as a value of the wrong type or a missing include.
     *
     * @since 1.0.0
     */
    public class Invalid internal constructor(diagnostics: List<ConfigDiagnostic>) : Opening<Nothing> {
        /**
         * Why, each with its pointer and place; never with a value.
         *
         * @since 1.0.0
         */
        public val diagnostics: List<ConfigDiagnostic> = diagnostics.immutableList()

        override fun toString(): String = "Invalid(diagnostics=${diagnostics.size})"
    }

    /**
     * A resource is no configuration text and [OnCorrupt] did not repair it.
     *
     * @property resource the name of the resource.
     * @since 1.0.0
     */
    public class Corrupt internal constructor(public val resource: String, diagnostics: List<ConfigDiagnostic>) :
        Opening<Nothing> {
        /**
         * Why, with the place in the text; never with a part of it.
         *
         * @since 1.0.0
         */
        public val diagnostics: List<ConfigDiagnostic> = diagnostics.immutableList()

        override fun toString(): String = "Corrupt($resource, diagnostics=${diagnostics.size})"
    }

    /**
     * A resource was written by a newer version of the definition, under [OnNewer.Fail].
     *
     * @property resource the name of the resource.
     * @property stored the version of the resource.
     * @property supported the version of the definition.
     * @since 1.0.0
     */
    public class TooNew internal constructor(
        public val resource: String,
        public val stored: Int,
        public val supported: Int,
    ) : Opening<Nothing> {
        private val facts: List<Any?> get() = listOf(resource, stored, supported)

        override fun equals(other: Any?): Boolean = other is TooNew && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "TooNew($resource, stored=$stored, supported=$supported)"
    }

    /**
     * The storage could not be read or locked, or the store is closed.
     *
     * @property resource the name of the resource that failed, or `null` if none is to blame.
     * @property failure why.
     * @since 1.0.0
     */
    public class Unavailable internal constructor(public val resource: String?, public val failure: StorageFailure) :
        Opening<Nothing> {
        private val facts: List<Any?> get() = listOf(resource, failure)

        override fun equals(other: Any?): Boolean = other is Unavailable && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Unavailable(${resource ?: "store"}, $failure)"
    }
}
