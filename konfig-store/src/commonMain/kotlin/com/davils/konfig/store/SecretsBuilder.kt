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

import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.secret.SecretResolver
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration

/**
 * Declares the resolvers of the secret references of the configurations of a store, such as
 * `environmentSecrets()` for `${env:…}` and [fileSecrets] for `${file:…}`.
 *
 * A builder is used once and is not safe to share between threads.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class SecretsBuilder internal constructor() : ValidatingBuilder<SecretOptions>() {
    private val resolvers: MutableList<SecretResolver> = mutableListOf()

    /**
     * How long a resolver may take for one reference, positive and at most
     * [ConfigurationLimits.MAX_SECRET_TIMEOUT]; [ConfigurationLimits.DEFAULT_SECRET_TIMEOUT] by default.
     *
     * @since 1.0.0
     */
    public var timeout: Duration = ConfigurationLimits.DEFAULT_SECRET_TIMEOUT

    override val subject: String get() = "secrets"

    /**
     * Adds the resolver of one scheme, at most [ConfigurationLimits.MAX_SECRET_RESOLVERS] and one per scheme.
     *
     * @param resolver the resolver.
     * @since 1.0.0
     */
    public fun resolver(resolver: SecretResolver) {
        checkOpen()
        resolvers += resolver
    }

    override fun assemble(): SecretOptions = SecretOptions(resolvers = resolvers, timeout = timeout)
}
