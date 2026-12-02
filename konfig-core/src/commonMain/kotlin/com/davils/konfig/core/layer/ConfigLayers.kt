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

package com.davils.konfig.core.layer

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.knot.environment.Environment
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.internal.Coercion
import com.davils.konfig.core.internal.EnvironmentPaths
import com.davils.konfig.core.internal.Position
import com.davils.konfig.core.internal.Words
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.violation.Severity

/**
 * Reads the layers of the environment and of overrides.
 *
 * An environment variable names a property by the prefix of the configuration, an underscore and the tokens of
 * its pointer in upper snake case joined by two underscores: `APP_DATABASE__MAX_POOL` sets `/database/maxPool`,
 * `APP_SERVERS__0__HOST` the host of the first server and `APP_LABELS__TEAM` the key `team` of a map, whose key is
 * the token in lower case. A value is read by the kind of its property and never parsed as YAML: a boolean is
 * `true` or `false` in any case, a number is a decimal number, an empty value of a property that may be `null`
 * other than a text is `null`, and every other value is text. A value that does not fit stays text, so that the
 * resolution rejects it with a diagnostic at its pointer.
 *
 * @since 1.0.0
 */
public object ConfigLayers {
    private const val SEPARATOR: String = "__"

    /**
     * Returns whether [prefix] can prefix the environment variables of a configuration: upper snake case, such as
     * `APP` or `MY_APP`, of at most [ConfigurationLimits.MAX_PREFIX_LENGTH] characters.
     *
     * @param prefix the prefix to check.
     * @return `true` if it can.
     * @since 1.0.0
     */
    public fun isValidPrefix(prefix: String): Boolean =
        prefix.length <= ConfigurationLimits.MAX_PREFIX_LENGTH && Words.isValidPrefix(prefix)

    /**
     * Returns the name of the environment variable that sets the value at [pointer].
     *
     * @param prefix the prefix, such as `APP`.
     * @param pointer the place of the value, such as `/database/maxPool`.
     * @return the name, such as `APP_DATABASE__MAX_POOL`.
     * @throws IllegalArgumentException if [prefix] is no valid prefix.
     * @since 1.0.0
     */
    public fun variableOf(prefix: String, pointer: JsonPointer): String {
        requirePrefix(prefix)
        return prefix + "_" + pointer.tokens.joinToString(SEPARATOR, transform = Words::wordOf)
    }

    /**
     * Reads one layer of role [LayerRole.Environment] per variable of [environment] with the prefix [prefix] that
     * names a value of [definition], in the order of their names.
     *
     * At most [com.davils.konfig.core.policy.ConfigLimits.maxEnvironmentOverrides] variables are read;
     * the rest are reported once. A variable that names no value, or a property listed in
     * [ConfigDefinition.environmentCollisions], is skipped. No value of a variable appears in a diagnostic.
     *
     * @param definition the configuration.
     * @param prefix the prefix, such as `APP`.
     * @param environment the environment to read.
     * @return the layers and what was refused.
     * @throws IllegalArgumentException if [prefix] is no valid prefix.
     * @since 1.0.0
     */
    public fun environment(definition: ConfigDefinition<*>, prefix: String, environment: Environment): LayerReading {
        requirePrefix(prefix)
        val start = prefix + "_"
        val names = environment.names.filter { name -> name.startsWith(start) }.sorted()
        val limit = definition.limits.maxEnvironmentOverrides
        val paths = EnvironmentPaths(definition.serializer.descriptor)
        val read = names.take(limit)
        val variables = read.mapNotNull { name -> environment.variable(name)?.let { value -> name to value } }
        val layers = variables.mapNotNull { (name, value) ->
            val position = paths.pointerOf(name.removePrefix(start).split(SEPARATOR))
            position?.let { found -> layerOf(name, found, value) }
        }
        val refused = listOf(tooMany("variables with the prefix ${SafeText.quoted(start)}", limit))
            .filter { names.size > limit }
        return LayerReading(layers, refused)
    }

    /**
     * Reads one layer of role [LayerRole.Override] per entry of [values], read by the kind of the property at its
     * pointer like an environment variable.
     *
     * At most [ConfigurationLimits.MAX_OVERRIDES] overrides are read; the rest are reported once.
     *
     * @param definition the configuration.
     * @param values the overrides by the pointer of their value.
     * @return the layers and what was refused.
     * @since 1.0.0
     */
    public fun overrides(definition: ConfigDefinition<*>, values: Map<JsonPointer, String>): LayerReading {
        val limit = ConfigurationLimits.MAX_OVERRIDES
        val layers = values.entries.take(limit).map { (pointer, text) ->
            val position = definition.walk.navigate(pointer, null)
            ConfigLayer(
                origin = ConfigOrigin.Override,
                role = LayerRole.Override,
                content = Coercion.coerced(position, text),
                at = pointer,
            )
        }
        val refused = listOf(tooMany("overrides", limit)).filter { values.size > limit }
        return LayerReading(layers, refused)
    }

    private fun layerOf(name: String, position: Position, value: String): ConfigLayer = ConfigLayer(
        origin = ConfigOrigin.Environment(name),
        role = LayerRole.Environment,
        content = Coercion.coerced(position, value),
        at = position.pointer,
    )

    private fun tooMany(subject: String, limit: Int): ConfigDiagnostic = ConfigDiagnostic(
        pointer = JsonPointer.ROOT,
        code = ConfigurationViolationCodes.TOO_MANY,
        severity = Severity.Error,
        message = "More than $limit $subject are set; the rest are ignored",
    )

    private fun requirePrefix(prefix: String) {
        require(isValidPrefix(prefix)) { "${SafeText.quoted(prefix)} is no upper snake case prefix" }
    }
}
