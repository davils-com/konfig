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

package com.davils.konfig.store.history

import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.StoreViolationCodes
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlin.time.Duration

/**
 * How a store keeps the history of a configuration, declared with [HistoryBuilder].
 *
 * @property isEnabled see [HistoryBuilder.isEnabled].
 * @property maxEntries see [HistoryBuilder.maxEntries].
 * @property maxSize see [HistoryBuilder.maxSize].
 * @property maxAge see [HistoryBuilder.maxAge].
 * @property grace see [HistoryBuilder.grace].
 * @since 1.0.0
 */
public class HistoryPolicy internal constructor(
    public val isEnabled: Boolean,
    public val maxEntries: Int,
    public val maxSize: Long,
    public val maxAge: Duration,
    public val grace: Duration,
) : Validatable {
    private val facts: List<Any> get() = listOf(isEnabled, maxEntries, maxSize, maxAge, grace)

    override fun ValidationScope.validate() {
        if (maxEntries !in 1..StoreLimits.HARD_HISTORY_ENTRIES) {
            fail(
                ::maxEntries,
                "must lie between 1 and ${StoreLimits.HARD_HISTORY_ENTRIES}",
                StoreViolationCodes.INVALID_LIMIT,
            )
        }
        if (maxSize !in 1L..StoreLimits.HARD_HISTORY_SIZE) {
            fail(
                ::maxSize,
                "must lie between 1 and ${StoreLimits.HARD_HISTORY_SIZE}",
                StoreViolationCodes.INVALID_LIMIT,
            )
        }
        if (!maxAge.isPositive()) fail(::maxAge, "must be positive", StoreViolationCodes.INVALID_SETTING)
        if (grace.isNegative()) fail(::grace, "must not be negative", StoreViolationCodes.INVALID_SETTING)
    }

    override fun equals(other: Any?): Boolean = other is HistoryPolicy && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String =
        "HistoryPolicy(isEnabled=$isEnabled, maxEntries=$maxEntries, maxSize=$maxSize, maxAge=$maxAge, grace=$grace)"

    internal companion object {
        val Default: HistoryPolicy = HistoryBuilder().build()
    }
}
