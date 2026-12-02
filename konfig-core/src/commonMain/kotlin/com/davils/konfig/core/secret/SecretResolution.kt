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

package com.davils.konfig.core.secret

import kotlin.time.Duration

/**
 * The answer of a [SecretResolver].
 *
 * @since 1.0.0
 */
public sealed interface SecretResolution {
    /**
     * The secret was found.
     *
     * @property secret the secret.
     * @property lease how long the secret stays valid, after which a store resolves it again, or `null` if it does
     * not expire.
     * @throws IllegalArgumentException if [lease] is not positive.
     * @since 1.0.0
     */
    public class Resolved(public val secret: Secret, public val lease: Duration? = null) : SecretResolution {
        init {
            require(lease == null || lease.isPositive()) { "The lease of a secret must be positive" }
        }

        private val facts: List<Any?> get() = listOf(secret, lease)

        override fun equals(other: Any?): Boolean = other is Resolved && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Resolved(lease=${lease ?: "none"})"
    }

    /**
     * Nothing is stored at the locator.
     *
     * @since 1.0.0
     */
    public object Missing : SecretResolution {
        override fun toString(): String = "Missing"
    }

    /**
     * The resolver could not look the secret up, such as when its source is unavailable.
     *
     * @since 1.0.0
     */
    public object Failed : SecretResolution {
        override fun toString(): String = "Failed"
    }
}
