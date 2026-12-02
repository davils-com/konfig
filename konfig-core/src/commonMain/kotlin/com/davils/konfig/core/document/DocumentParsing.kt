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

package com.davils.konfig.core.document

import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * The result of [ConfigDocuments.parse].
 *
 * @since 1.0.0
 */
public sealed interface DocumentParsing {
    /**
     * The text is a configuration text.
     *
     * @property document the parsed text.
     * @since 1.0.0
     */
    public class Parsed internal constructor(public val document: ConfigDocument) : DocumentParsing {
        private val facts: List<Any> get() = listOf(document)

        override fun equals(other: Any?): Boolean = other is Parsed && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Parsed($document)"
    }

    /**
     * The text is no configuration text.
     *
     * @since 1.0.0
     */
    public class Failed internal constructor(diagnostics: List<ConfigDiagnostic>) : DocumentParsing {
        /**
         * Why, with the place in the text where it was found.
         *
         * @since 1.0.0
         */
        public val diagnostics: List<ConfigDiagnostic> = diagnostics.immutableList()

        /**
         * Whether the text exceeds a limit of its definition, rather than being malformed.
         *
         * @since 1.0.0
         */
        public val isTooLarge: Boolean
            get() = diagnostics.any { diagnostic -> diagnostic.code == ConfigurationViolationCodes.TOO_LARGE }

        override fun toString(): String = "Failed(diagnostics=${diagnostics.size})"
    }
}
