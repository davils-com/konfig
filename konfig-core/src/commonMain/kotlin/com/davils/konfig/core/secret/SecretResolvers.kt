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

/**
 * The scheme of the resolver of environment variables, as in `${env:DATABASE_PASSWORD}`.
 *
 * @since 1.0.0
 */
public const val ENVIRONMENT_SCHEME: String = "env"

/**
 * Returns a resolver of the scheme [ENVIRONMENT_SCHEME] that reads the variable a reference names from
 * [environment]. A variable that is not set is [SecretResolution.Missing]; its value never leaves the [Secret].
 *
 * @param environment the environment to read; [Environment.SYSTEM] by default, an `environment { }` in tests.
 * @return the resolver.
 * @since 1.0.0
 */
public fun environmentSecrets(environment: Environment = Environment.SYSTEM): SecretResolver =
    EnvironmentSecretResolver(environment)
