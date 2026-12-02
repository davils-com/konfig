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

package com.davils.konfig.testing.migration

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.violation.ViolationCode

/**
 * One failure of a migration contract: the [check] it broke, the [sample] and [version] it concerns and the [pointer]
 * where the trees differ or the diagnostic points.
 *
 * The [message] names versions, pointers and codes, never a value of a configuration; the messages of diagnostics of
 * the core it quotes are escaped already.
 *
 * @property check the check it broke.
 * @property sample the name of the sample, or `null` for a failure of the chain or of the coverage.
 * @property version the version concerned: that of the sample, the version a round trip went down to or went
 * through, the version without a sample or the version no migration leads up from.
 * @property pointer where the failure lies in the tree.
 * @property code the code of the diagnostic of the core behind it, or `null`.
 * @property message what failed.
 * @since 1.0.0
 */
public class MigrationFailure internal constructor(
    public val check: MigrationCheck,
    public val sample: String?,
    public val version: Int,
    public val pointer: JsonPointer,
    public val code: ViolationCode?,
    public val message: String,
) {
    private val facts: List<Any?> get() = listOf(check, sample, version, pointer, code, message)

    /**
     * Tells whether [other] is the same failure.
     *
     * @param other the other value.
     * @return `true` if both are equal in every property.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is MigrationFailure && facts == other.facts

    /**
     * Returns a hash of the failure.
     *
     * @return the hash.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Returns the failure as one line, with the name of the sample and the pointer escaped.
     *
     * @return the failure.
     * @since 1.0.0
     */
    override fun toString(): String {
        val shownSample = sample?.let { name -> " sample ${SafeText.quoted(name)}" }.orEmpty()
        val shownCode = code?.let { found -> " ($found)" }.orEmpty()
        return "[$check]$shownSample version $version at ${SafeText.quoted(pointer.text)}$shownCode: $message"
    }
}
