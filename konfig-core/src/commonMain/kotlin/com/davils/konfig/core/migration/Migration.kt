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

package com.davils.konfig.core.migration

import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

/**
 * The step of a definition from version [from] to version [to], declared with `migration(from) { }` or
 * `migrate<Old, New>(from) { }`.
 *
 * @since 1.0.0
 */
public class Migration internal constructor(
    from: Int,
    internal val up: MigrationStep,
    internal val down: MigrationStep?,
    private val ups: Int,
    private val downs: Int,
) : Validatable {
    /**
     * The version a text has before the step, at least 1.
     *
     * @since 1.0.0
     */
    @Suppress("CanBePrimaryConstructorProperty")
    public val from: Int = from

    /**
     * The version a text has after the step.
     *
     * @since 1.0.0
     */
    public val to: Int get() = from + 1

    /**
     * Whether the step has a way back, so that a text can be downgraded across it.
     *
     * @since 1.0.0
     */
    public val isReversible: Boolean get() = down != null

    override fun ValidationScope.validate() {
        if (from !in 1 until ConfigurationLimits.MAX_VERSION) {
            fail(
                ::from,
                "must lie between 1 and ${ConfigurationLimits.MAX_VERSION - 1}",
                ConfigurationViolationCodes.INVALID_MIGRATION,
            )
        }
        if (ups != 1) fail("needs exactly one up step, but has $ups", ConfigurationViolationCodes.INVALID_MIGRATION)
        if (downs > 1) fail("has $downs down steps, but may have one", ConfigurationViolationCodes.INVALID_MIGRATION)
    }

    override fun toString(): String = "Migration($from -> $to, isReversible=$isReversible)"
}
