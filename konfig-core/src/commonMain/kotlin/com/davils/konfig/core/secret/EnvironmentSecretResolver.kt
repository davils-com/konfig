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

import com.davils.knot.environment.Environment

internal class EnvironmentSecretResolver(private val environment: Environment) : SecretResolver {
    override val scheme: String = ENVIRONMENT_SCHEME

    override suspend fun resolve(locator: String): SecretResolution {
        val value = environment.variable(locator) ?: return SecretResolution.Missing
        return SecretResolution.Resolved(Secret(value))
    }

    override fun toString(): String = "EnvironmentSecretResolver"
}
