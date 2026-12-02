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

package com.davils.konfig.testing.migration

import com.davils.kaml.serialization.YamlFormat
import com.davils.kaml.serialization.yamlFormat
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.resolve.resolver
import com.davils.konfig.core.secret.SecretResolver
import com.davils.konfig.testing.TestingLimits
import com.davils.konfig.testing.internal.SampleSource
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.failure.contained
import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer
import kotlin.time.Duration

/**
 * Declares the samples and the options of a [MigrationContract] of a definition of `T`.
 *
 * A sample is a text or a value of one version of the definition. Texts are what a released application wrote, so
 * check in one per version, never edit it and add one for every new version; a value of an older version is encoded
 * with the serializer of the model of that version, which the application keeps for its typed migrations. Secrets of
 * a value are encoded masked, so a sample that needs a secret is a text with a secret reference and a resolver of
 * [secrets]. At most [TestingLimits.MAX_SAMPLES] samples are kept; a builder that declares more reports it once.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class MigrationContractBuilder<T> internal constructor(private val definition: ConfigDefinition<T>) :
    ValidatingBuilder<MigrationContract<T>>() {
    private val samples: MutableList<MigrationSample> = mutableListOf()
    private val resolvers: MutableList<SecretResolver> = mutableListOf()
    private var isOverflowing: Boolean = false
    private var unencodable: Int = 0

    private val format: YamlFormat by lazy {
        val chosen = definition.limits.yaml
        yamlFormat {
            yaml { limits = chosen }
            isUnknownKeyIgnored = true
            isDefaultEncoded = true
            hasExplicitNulls = true
        }
    }

    override val subject: String get() = "migration contract"

    /**
     * The defaults the upgraded samples are resolved over, as an application opens the definition with them.
     *
     * @since 1.0.0
     */
    public var defaults: T? = null

    /**
     * How long the resolution of a secret of a sample may take.
     *
     * @since 1.0.0
     */
    public var secretTimeout: Duration = ConfigurationLimits.DEFAULT_SECRET_TIMEOUT

    /**
     * The key the contract adds to the root of every sample that is a mapping to check that unknown keys survive;
     * it must not be a property of any version of the model. At most [TestingLimits.MAX_PROBE_LENGTH] characters,
     * not starting with `$`.
     *
     * @since 1.0.0
     */
    public var unknownKey: String = DEFAULT_UNKNOWN_KEY

    /**
     * Whether every version from the oldest to the current one needs a sample; on by default, as the contract of a
     * definition with migrations demands.
     *
     * @since 1.0.0
     */
    public var isEveryVersionSampled: Boolean = true

    /**
     * Adds [resolver] for the secret references of the samples.
     *
     * @param resolver the resolver.
     * @since 1.0.0
     */
    public fun secrets(resolver: SecretResolver) {
        checkOpen()
        resolvers += resolver
    }

    /**
     * Declares the text [yaml] of [version] as the sample [name]. A text that declares its `$version` must declare
     * [version]; a text without one is read as [version].
     *
     * @param version the version of the text.
     * @param name the name of the sample, unique in the contract.
     * @param yaml the text, as an application of that version wrote it.
     * @since 1.0.0
     */
    public fun text(version: Int, name: String, yaml: String) {
        declare(MigrationSample(name = name, version = version, source = SampleSource.Text(yaml)))
    }

    /**
     * Declares [value] of [version], encoded with [serializer], as the sample [name].
     *
     * @param V the model of [version].
     * @param version the version of the value.
     * @param name the name of the sample, unique in the contract.
     * @param value the value.
     * @param serializer the serializer of the model of [version].
     * @since 1.0.0
     */
    public fun <V> value(version: Int, name: String, value: V, serializer: KSerializer<V>) {
        val node = contained { format.encodeToNode(serializer, value) }.getOrNull()
        if (node == null) unencodable += 1
        node?.let { found ->
            declare(
                MigrationSample(name = name, version = version, source = SampleSource.Node(found)),
            )
        }
    }

    /**
     * Declares [value] of [version], encoded with the serializer of [V], as the sample [name].
     *
     * @param V the model of [version].
     * @param version the version of the value.
     * @param name the name of the sample, unique in the contract.
     * @param value the value.
     * @since 1.0.0
     */
    public inline fun <reified V> value(version: Int, name: String, value: V) {
        value(version = version, name = name, value = value, serializer = serializer<V>())
    }

    /**
     * Declares [value] of the current version as the sample [name].
     *
     * @param name the name of the sample, unique in the contract.
     * @param value the value.
     * @since 1.0.0
     */
    public fun current(name: String, value: T) {
        value(version = definition.version, name = name, value = value, serializer = definition.serializer)
    }

    override fun assemble(): MigrationContract<T> {
        val chosen = defaults
        val timeout = secretTimeout
        val chosenResolvers = resolvers.toList()
        val built = definition.resolver {
            this.defaults = chosen
            secretTimeout = timeout
            chosenResolvers.forEach { resolver -> secrets(resolver) }
        }
        return MigrationContract(
            definition = definition,
            samples = samples,
            resolver = built,
            unknownKey = unknownKey,
            isEveryVersionSampled = isEveryVersionSampled,
            isOverflowing = isOverflowing,
            unencodable = unencodable,
        )
    }

    private fun declare(sample: MigrationSample) {
        checkOpen()
        if (samples.size >= TestingLimits.MAX_SAMPLES) {
            isOverflowing = true
            return
        }
        samples += sample
    }

    /**
     * Holds the defaults.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The default unknown key, `x-migration-contract`.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_UNKNOWN_KEY: String = "x-migration-contract"
    }
}
