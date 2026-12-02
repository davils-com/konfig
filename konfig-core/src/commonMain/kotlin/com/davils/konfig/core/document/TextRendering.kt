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

package com.davils.konfig.core.document

import com.davils.konfig.core.diagnostic.ConfigDiagnostic

/**
 * The result of [ConfigTexts.rendering] and [ConfigTemplates.rendering]: a text, or why none could be written.
 * Rendering never throws, so a store can refuse to write instead of failing.
 *
 * @since 1.0.0
 */
public sealed interface TextRendering {
    /**
     * The text, or `null` if it was refused.
     *
     * @since 1.0.0
     */
    public val text: String?

    /**
     * The text could be written.
     *
     * @property text the text.
     * @since 1.0.0
     */
    public class Rendered internal constructor(override val text: String) : TextRendering {
        private val facts: List<Any> get() = listOf(text)

        override fun equals(other: Any?): Boolean = other is Rendered && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Rendered(${text.length} characters)"
    }

    /**
     * No text could be written; nothing should be written.
     *
     * @property diagnostic why, with the code [com.davils.konfig.core.ConfigurationViolationCodes.UNWRITABLE].
     * @since 1.0.0
     */
    public class Refused internal constructor(public val diagnostic: ConfigDiagnostic) : TextRendering {
        override val text: String? get() = null

        private val facts: List<Any> get() = listOf(diagnostic)

        override fun equals(other: Any?): Boolean = other is Refused && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Refused(${diagnostic.code})"
    }
}
