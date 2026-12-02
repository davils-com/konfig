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

package com.davils.konfig.core.diagnostic

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kore.core.Limits
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.violation.Severity
import com.davils.kore.core.validation.violation.ViolationCode

/**
 * A finding about a configuration: where it lies, what it is and how severe it is.
 *
 * A diagnostic never shows a value of the configuration, because a value may be a secret: it names the [pointer]
 * of the value, a stable [code] and a constant [message]. The message is escaped with `SafeText` of Kore and bounded
 * when the diagnostic is created, so it is safe to show and to log.
 *
 * @property pointer the place of the value the finding is about, [JsonPointer.ROOT] for the whole configuration.
 * @property code the stable code, such as `konfig.type`.
 * @property severity whether the finding rejects the configuration ([Severity.Error]) or only warns.
 * @param message the explanation, escaped and bounded to [Limits.MAX_MESSAGE_LENGTH] characters.
 * @property location the place in a text the value came from, or `null` if it came from no text.
 * @since 1.0.0
 */
public class ConfigDiagnostic(
    public val pointer: JsonPointer,
    public val code: ViolationCode,
    public val severity: Severity,
    message: String,
    public val location: ConfigLocation? = null,
) {
    /**
     * The escaped and bounded explanation.
     *
     * @since 1.0.0
     */
    public val message: String = SafeText.text(message, Limits.MAX_MESSAGE_LENGTH)

    /**
     * Whether the finding rejects the configuration.
     *
     * @since 1.0.0
     */
    public val isError: Boolean get() = severity == Severity.Error

    private val facts: List<Any?> get() = listOf(pointer, code, severity, message, location)

    override fun equals(other: Any?): Boolean = other is ConfigDiagnostic && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String {
        val place = location?.let { found -> " ($found)" }.orEmpty()
        return "$severity at '$pointer'$place [$code]: $message"
    }
}
