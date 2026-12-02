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

package com.davils.konfig.core.policy

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

/**
 * How a definition treats unknown keys, secrets in plain text and rejected configurations.
 *
 * @property onUnknown see [ConfigPoliciesBuilder.onUnknown].
 * @property onPlaintextSecret see [ConfigPoliciesBuilder.onPlaintextSecret].
 * @property onInvalid see [ConfigPoliciesBuilder.onInvalid].
 * @since 1.0.0
 */
public class ConfigPolicies internal constructor(
    public val onUnknown: OnUnknown,
    public val onPlaintextSecret: OnPlaintextSecret,
    public val onInvalid: OnInvalid,
) : Validatable {
    private val facts: List<Any> get() = listOf(onUnknown, onPlaintextSecret, onInvalid)

    override fun ValidationScope.validate(): Unit = Unit

    override fun equals(other: Any?): Boolean = other is ConfigPolicies && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String =
        "ConfigPolicies(onUnknown=$onUnknown, onPlaintextSecret=$onPlaintextSecret, onInvalid=$onInvalid)"

    /**
     * The default policies.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * Warns about unknown keys and secrets in plain text and fails on a rejected configuration.
         *
         * @since 1.0.0
         */
        public val Default: ConfigPolicies = ConfigPoliciesBuilder().build()
    }
}
