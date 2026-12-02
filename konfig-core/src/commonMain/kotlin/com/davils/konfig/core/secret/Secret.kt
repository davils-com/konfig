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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import kotlinx.serialization.Serializable

/**
 * A secret value of a configuration, such as a password.
 *
 * A property of this type is recognised as a secret by its type, not by its name: only it may hold a reference such
 * as `${env:DATABASE_PASSWORD}` in a configuration text, it is redacted in every template, diagnostic and change,
 * and a planner writes its reference back instead of its value. [toString] and every encoding of the model show
 * `SafeText.REDACTED` instead of the value; only [reveal] shows it.
 *
 * ```kotlin
 * @Serializable
 * data class Database(val user: String, val password: Secret)
 * ```
 *
 * @param value the secret value.
 * @since 1.0.0
 */
@Serializable(with = SecretSerializer::class)
public class Secret(private val value: String) {
    /**
     * Returns the secret value. Never log, show or store it.
     *
     * @return the secret value.
     * @since 1.0.0
     */
    public fun reveal(): String = value

    override fun equals(other: Any?): Boolean = other is Secret && value == other.value

    override fun hashCode(): Int = value.hashCode()

    override fun toString(): String = SafeText.REDACTED
}
