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

package com.davils.konfig.core.secret

import com.davils.konfig.core.ConfigurationLimits
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.naming.NameRule
import com.davils.kore.core.naming.nameRule
import com.davils.kore.core.text.SafeText

/**
 * A reference to a secret, written `${scheme:locator}` in a configuration text, such as `${env:DATABASE_PASSWORD}`.
 *
 * A reference is honoured only at a property of type [Secret] and only when it came from a configuration text; a
 * [SecretResolver] of its [scheme] resolves its [locator].
 *
 * @property scheme the lower-case kebab name of the resolver, such as `env`.
 * @property locator what the resolver looks up, such as the name of a variable; never empty and without `}`.
 * @throws IllegalArgumentException if the scheme or the locator breaks its rule or the reference is longer than
 * [ConfigurationLimits.MAX_REFERENCE_LENGTH].
 * @since 1.0.0
 */
public class SecretReference(public val scheme: String, public val locator: String) {
    init {
        require(isValid(scheme, locator)) { "${SafeText.quoted(scheme)} and its locator form no secret reference" }
    }

    /**
     * The reference as it is written in a text, such as `${env:DATABASE_PASSWORD}`.
     *
     * @since 1.0.0
     */
    public val text: String get() = "$OPEN$scheme:$locator$CLOSE"

    private val facts: List<String> get() = listOf(scheme, locator)

    override fun equals(other: Any?): Boolean = other is SecretReference && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String = SafeText.text(text)

    /**
     * Reads references.
     *
     * @since 1.0.0
     */
    public companion object {
        private const val OPEN: String = $$"${"

        private const val CLOSE: String = "}"

        private const val SEPARATOR: Char = ':'

        private val SCHEME: NameRule = nameRule {
            maxLength = ConfigurationLimits.MAX_NAME_LENGTH
            example = "env"
        }

        /**
         * Reads a reference written `${scheme:locator}`, or returns `null` if [text] is no reference.
         *
         * @param text the text to read; a text longer than [ConfigurationLimits.MAX_REFERENCE_LENGTH] is no
         * reference.
         * @return the reference, or `null`.
         * @since 1.0.0
         */
        public fun parseOrNull(text: String): SecretReference? {
            val isFramed = text.length <= ConfigurationLimits.MAX_REFERENCE_LENGTH &&
                text.startsWith(OPEN) &&
                text.endsWith(CLOSE)
            if (!isFramed) return null
            val inner = text.substring(startIndex = OPEN.length, endIndex = text.length - CLOSE.length)
            val scheme = inner.substringBefore(SEPARATOR, missingDelimiterValue = "")
            val locator = inner.substringAfter(SEPARATOR, missingDelimiterValue = "")
            val valid = scheme.takeIf { candidate -> isValid(candidate, locator) }
            return valid?.let { found -> SecretReference(found, locator) }
        }

        private fun isValid(scheme: String, locator: String): Boolean {
            val length = OPEN.length + scheme.length + 1 + locator.length + CLOSE.length
            val isBounded = length <= ConfigurationLimits.MAX_REFERENCE_LENGTH
            return isBounded && SCHEME.matches(scheme) && locator.isNotEmpty() && CLOSE !in locator
        }
    }
}
