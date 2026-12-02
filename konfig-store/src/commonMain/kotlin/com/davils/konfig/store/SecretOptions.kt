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

package com.davils.konfig.store

import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.secret.SecretResolver
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlin.time.Duration

/**
 * The resolvers of secret references of a store, declared with [SecretsBuilder].
 *
 * @property timeout see [SecretsBuilder.timeout].
 * @since 1.0.0
 */
public class SecretOptions internal constructor(resolvers: List<SecretResolver>, public val timeout: Duration) :
    Validatable {
    /**
     * The resolvers, one per scheme.
     *
     * @since 1.0.0
     */
    public val resolvers: List<SecretResolver> = resolvers.immutableList()

    override fun ValidationScope.validate() {
        val isTimely = timeout.isPositive() && timeout <= ConfigurationLimits.MAX_SECRET_TIMEOUT
        if (!isTimely) {
            fail(
                ::timeout,
                "must be positive and at most ${ConfigurationLimits.MAX_SECRET_TIMEOUT}",
                StoreViolationCodes.INVALID_SETTING,
            )
        }
        if (resolvers.size > ConfigurationLimits.MAX_SECRET_RESOLVERS) {
            fail(
                ::resolvers,
                "may hold at most ${ConfigurationLimits.MAX_SECRET_RESOLVERS} resolvers",
                StoreViolationCodes.TOO_MANY,
            )
        }
        val schemes = resolvers.map(SecretResolver::scheme)
        if (schemes.distinct().size != schemes.size) {
            fail(::resolvers, "must not repeat a scheme", StoreViolationCodes.INVALID_SETTING)
        }
    }

    override fun toString(): String = "SecretOptions(resolvers=${resolvers.size}, timeout=$timeout)"
}
