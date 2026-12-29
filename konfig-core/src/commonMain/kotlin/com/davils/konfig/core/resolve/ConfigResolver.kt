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

package com.davils.konfig.core.resolve

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kaml.serialization.YamlDecoding
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.internal.Defaults
import com.davils.konfig.core.internal.Findings
import com.davils.konfig.core.internal.Merging
import com.davils.konfig.core.internal.SecretPass
import com.davils.konfig.core.internal.TypeNames
import com.davils.konfig.core.internal.Walked
import com.davils.konfig.core.internal.Writing
import com.davils.konfig.core.layer.ConfigLayer
import com.davils.konfig.core.layer.ConfigOrigins
import com.davils.konfig.core.secret.SecretResolver
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.failure.isolated
import com.davils.kore.core.naming.NameRule
import com.davils.kore.core.naming.nameRule
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.violation.Severity
import kotlin.time.Duration

private const val UNNAMED: String = "an exception"

private val SCHEME: NameRule = nameRule {
    maxLength = ConfigurationLimits.MAX_NAME_LENGTH
    example = "env"
}

/**
 * Resolves the layers of a configuration into its value, created by [resolver].
 *
 * A resolution merges the layers in the order of [com.davils.konfig.core.layer.LayerRole] above the
 * defaults, reports unknown keys by the policy of the definition, resolves every secret reference of a text at a
 * property of type [com.davils.konfig.core.secret.Secret] with its resolver within [timeout], decodes the
 * merged tree and validates the value. It does no I/O of its own beyond what its secret resolvers do, and the
 * resolved secrets stay in the value: [Resolution.Resolved.node] keeps every reference as written.
 *
 * A resolver is immutable and safe to share; [resolve] can run concurrently.
 *
 * @param T the type of the model.
 * @property definition the configuration.
 * @param defaults the value beneath every layer, or `null` for the defaults of the model.
 * @param resolvers the resolvers of secret references.
 * @property timeout how long a secret resolver may take for one reference.
 * @since 1.0.0
 */
public class ConfigResolver<T> internal constructor(
    public val definition: ConfigDefinition<T>,
    private val defaults: T?,
    resolvers: List<SecretResolver>,
    public val timeout: Duration,
) : Validatable {
    /**
     * The resolvers of secret references.
     *
     * @since 1.0.0
     */
    public val resolvers: List<SecretResolver> = resolvers.immutableList()

    private val defaultsNode: YamlNode? by lazy { Defaults.nodeOf(definition, defaults) }

    /**
     * Resolves [layers].
     *
     * At most [ConfigurationLimits.MAX_LAYERS] layers are taken; more are reported as an error.
     *
     * @param layers the layers, in the order of their scopes.
     * @return the value, or the diagnostics that reject the configuration.
     * @since 1.0.0
     */
    public suspend fun resolve(layers: List<ConfigLayer>): Resolution<T> {
        val merging = Merging(definition, defaultsNode)
        val (origins, diagnostics) = merging.merged(layers.take(ConfigurationLimits.MAX_LAYERS))
        val findings = Findings(definition, origins)
        val walked = definition.walk.walk(origins.node)
        val byScheme = resolvers.associateBy(SecretResolver::scheme)
        val secrets = SecretPass(definition, byScheme, timeout).resolved(origins, walked.secrets)
        val excess = listOf(tooMany(layers.size)).filter { layers.size > ConfigurationLimits.MAX_LAYERS }
        val unwritable = listOf(Writing.UNWRITABLE).filter { defaults != null && defaultsNode == null }
        val problems = buildList {
            addAll(excess)
            addAll(unwritable)
            addAll(diagnostics)
            addAll(findings.unknown(walked.unknown))
            addAll(secrets.diagnostics)
            addAll(findings.located(definition.schemaCheck.check(origins.node)))
        }
        val resolving = Resolving(origins = origins, findings = findings, walked = walked, problems = problems)
        if (problems.any(ConfigDiagnostic::isError)) return Resolution.Rejected(problems, origins)
        return decoded(resolving, secrets)
    }

    private fun decoded(resolving: Resolving, secrets: SecretPass.SecretOutcome): Resolution<T> =
        when (val decoding = definition.revealing.decodeOrFailure(definition.serializer, secrets.node)) {
            is YamlDecoding.Failed -> {
                resolving.rejected(
                    resolving.findings.decoding(resolving.walked, decoding.diagnostics),
                )
            }

            is YamlDecoding.Decoded -> {
                validated(resolving, secrets, decoding.value)
            }
        }

    private fun validated(resolving: Resolving, secrets: SecretPass.SecretOutcome, value: T): Resolution<T> {
        val checked = isolated { definition.violationsOf(value) }
        val violations = resolving.findings.violations(checked.getOrDefault(emptyList()))
        val failure = checked.exceptionOrNull()?.let { thrown ->
            val name = TypeNames.nameOf(thrown) ?: UNNAMED
            resolving.findings.of(
                pointer = JsonPointer.ROOT,
                code = ConfigurationViolationCodes.INVALID,
                severity = Severity.Error,
                message = "The validation failed with $name",
            )
        }
        val diagnostics = violations + listOfNotNull(failure)
        if (diagnostics.any(ConfigDiagnostic::isError)) return resolving.rejected(diagnostics)
        return Resolution.Resolved(
            value = value,
            origins = resolving.origins,
            diagnostics = resolving.problems + diagnostics,
            leases = secrets.leases,
            unknown = resolving.walked.unknown.map { key -> key.pointer },
            plaintext = secrets.plaintext,
        )
    }

    private fun tooMany(count: Int): ConfigDiagnostic = ConfigDiagnostic(
        pointer = JsonPointer.ROOT,
        code = ConfigurationViolationCodes.TOO_MANY,
        severity = Severity.Error,
        message = "$count layers exceed the limit of ${ConfigurationLimits.MAX_LAYERS}",
    )

    override fun ValidationScope.validate() {
        val isTimely = timeout.isPositive() && timeout <= ConfigurationLimits.MAX_SECRET_TIMEOUT
        if (!isTimely) {
            fail(
                ::timeout,
                "must be positive and at most ${ConfigurationLimits.MAX_SECRET_TIMEOUT}",
                ConfigurationViolationCodes.INVALID_RESOLVER,
            )
        }
        if (resolvers.size > ConfigurationLimits.MAX_SECRET_RESOLVERS) {
            val message = "may hold at most ${ConfigurationLimits.MAX_SECRET_RESOLVERS} resolvers"
            fail(::resolvers, message, ConfigurationViolationCodes.INVALID_RESOLVER)
        }
        val schemes = resolvers.map(SecretResolver::scheme)
        val isDistinct = schemes.distinct().size == schemes.size
        if (!isDistinct) fail(::resolvers, "must not repeat a scheme", ConfigurationViolationCodes.INVALID_RESOLVER)
        val isNamed = schemes.all(SCHEME::matches)
        if (!isNamed) {
            fail(
                ::resolvers,
                "must name every scheme in lower-case kebab case",
                ConfigurationViolationCodes.INVALID_RESOLVER,
            )
        }
    }

    override fun toString(): String = "ConfigResolver(${definition.id}, resolvers=${resolvers.size}, timeout=$timeout)"

    private class Resolving(
        val origins: ConfigOrigins,
        val findings: Findings,
        val walked: Walked,
        val problems: List<ConfigDiagnostic>,
    ) {
        fun rejected(more: List<ConfigDiagnostic>): Resolution.Rejected = Resolution.Rejected(problems + more, origins)
    }
}
