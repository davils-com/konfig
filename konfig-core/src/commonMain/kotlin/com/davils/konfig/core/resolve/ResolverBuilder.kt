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

package com.davils.konfig.core.resolve

import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.secret.SecretResolver
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration

/**
 * Declares a [ConfigResolver] inside [resolver]: the defaults of the application and the resolvers of secrets.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ResolverBuilder<T> internal constructor(private val definition: ConfigDefinition<T>) :
    ValidatingBuilder<ConfigResolver<T>>() {
    private val resolvers: MutableList<SecretResolver> = mutableListOf()

    override val subject: String get() = "configuration resolver"

    /**
     * The defaults beneath every layer, or `null`, the default, for the defaults of the model.
     *
     * @since 1.0.0
     */
    public var defaults: T? = null

    /**
     * How long a secret resolver may take for one reference, positive and at most
     * [ConfigurationLimits.MAX_SECRET_TIMEOUT]; [ConfigurationLimits.DEFAULT_SECRET_TIMEOUT] by default.
     *
     * @since 1.0.0
     */
    public var secretTimeout: Duration = ConfigurationLimits.DEFAULT_SECRET_TIMEOUT

    /**
     * Adds the resolver of the secret references of one scheme, at most
     * [ConfigurationLimits.MAX_SECRET_RESOLVERS] and one per scheme.
     *
     * @param resolver the resolver, such as `environmentSecrets()`.
     * @since 1.0.0
     */
    public fun secrets(resolver: SecretResolver) {
        checkOpen()
        resolvers += resolver
    }

    override fun assemble(): ConfigResolver<T> = ConfigResolver(
        definition = definition,
        defaults = defaults,
        resolvers = resolvers,
        timeout = secretTimeout,
    )
}

/**
 * Creates the resolver of this configuration.
 *
 * @param T the type of the model.
 * @param block declares the defaults and the resolvers of secrets.
 * @return the resolver.
 * @throws com.davils.kore.core.validation.report.ValidationException if the declaration breaks a rule.
 * @since 1.0.0
 */
public fun <T> ConfigDefinition<T>.resolver(block: ResolverBuilder<T>.() -> Unit = {}): ConfigResolver<T> {
    val builder = ResolverBuilder(this)
    builder.block()
    return builder.build()
}
