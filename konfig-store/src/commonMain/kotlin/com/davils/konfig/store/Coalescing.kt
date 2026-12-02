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

package com.davils.konfig.store

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlin.time.Duration

/**
 * How the writes of a configuration are coalesced, declared with [CoalescingBuilder].
 *
 * @property debounce see [CoalescingBuilder.debounce].
 * @property maxDelay see [CoalescingBuilder.maxDelay].
 * @since 1.0.0
 */
public class Coalescing internal constructor(public val debounce: Duration, public val maxDelay: Duration) :
    Validatable {
    private val facts: List<Duration> get() = listOf(debounce, maxDelay)

    override fun ValidationScope.validate() {
        if (!debounce.isPositive()) fail(::debounce, "must be positive", StoreViolationCodes.INVALID_SETTING)
        if (maxDelay < debounce) {
            fail(
                ::maxDelay,
                "must not be shorter than the debounce",
                StoreViolationCodes.INVALID_SETTING,
            )
        }
    }

    override fun equals(other: Any?): Boolean = other is Coalescing && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String = "Coalescing(debounce=$debounce, maxDelay=$maxDelay)"
}
