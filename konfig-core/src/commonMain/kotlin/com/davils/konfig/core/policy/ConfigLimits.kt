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

package com.davils.konfig.core.policy

import com.davils.kaml.core.limit.YamlLimits
import com.davils.kaml.core.limit.yamlLimits
import com.davils.kaml.schema.JsonSchemaLimits
import com.davils.kaml.schema.jsonSchemaLimits
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlin.reflect.KProperty

/**
 * The limits of one definition, within the ceilings of [ConfigurationLimits].
 *
 * @property maxTextLength see [ConfigLimitsBuilder.maxTextLength].
 * @property maxDepth see [ConfigLimitsBuilder.maxDepth].
 * @property maxNodes see [ConfigLimitsBuilder.maxNodes].
 * @property maxIncludes see [ConfigLimitsBuilder.maxIncludes].
 * @property maxIncludeDepth see [ConfigLimitsBuilder.maxIncludeDepth].
 * @property maxFiles see [ConfigLimitsBuilder.maxFiles].
 * @property maxEnvironmentOverrides see [ConfigLimitsBuilder.maxEnvironmentOverrides].
 * @property maxSchemaSteps see [ConfigLimitsBuilder.maxSchemaSteps].
 * @since 1.0.0
 */
public class ConfigLimits internal constructor(
    public val maxTextLength: Int,
    public val maxDepth: Int,
    public val maxNodes: Long,
    public val maxIncludes: Int,
    public val maxIncludeDepth: Int,
    public val maxFiles: Int,
    public val maxEnvironmentOverrides: Int,
    public val maxSchemaSteps: Long,
) : Validatable {
    private val facts: List<Any>
        get() = listOf(
            maxTextLength,
            maxDepth,
            maxNodes,
            maxIncludes,
            maxIncludeDepth,
            maxFiles,
            maxEnvironmentOverrides,
            maxSchemaSteps,
        )

    /**
     * The limits of kaml a configuration text is parsed with: these limits, a single document and the bounds of
     * [ConfigurationLimits] for pointers.
     *
     * @since 1.0.0
     */
    public val yaml: YamlLimits by lazy {
        yamlLimits {
            maximumInputLength = maxTextLength
            maximumOutputLength = maxTextLength
            maximumScalarLength = maxTextLength
            maximumDepth = maxDepth
            maximumNodes = maxNodes
            maximumDocuments = 1
            maximumPointerLength = ConfigurationLimits.MAX_POINTER_LENGTH
            maximumPatchOperations = YamlLimits.HARD_PATCH_OPERATIONS
        }
    }

    /**
     * The limits of kaml-schema the JSON Schema of the definition is validated with: [maxSchemaSteps] steps and at
     * most [ConfigurationLimits.MAX_DIAGNOSTICS] errors.
     *
     * @since 1.0.0
     */
    public val schema: JsonSchemaLimits by lazy {
        jsonSchemaLimits {
            maximumEvaluationSteps = maxSchemaSteps
            maximumErrors = ConfigurationLimits.MAX_DIAGNOSTICS
        }
    }

    override fun ValidationScope.validate() {
        bounded(
            property = ::maxTextLength,
            value = maxTextLength.toLong(),
            ceiling = ConfigurationLimits.HARD_TEXT_LENGTH.toLong(),
        )
        bounded(
            property = ::maxDepth,
            value = maxDepth.toLong(),
            ceiling = ConfigurationLimits.HARD_DEPTH.toLong(),
        )
        bounded(
            property = ::maxNodes,
            value = maxNodes,
            ceiling = ConfigurationLimits.HARD_NODES,
        )
        bounded(
            property = ::maxIncludes,
            value = maxIncludes.toLong(),
            ceiling = ConfigurationLimits.HARD_INCLUDES.toLong(),
        )
        bounded(
            property = ::maxIncludeDepth,
            value = maxIncludeDepth.toLong(),
            ceiling = ConfigurationLimits.HARD_INCLUDE_DEPTH.toLong(),
        )
        bounded(
            property = ::maxFiles,
            value = maxFiles.toLong(),
            ceiling = ConfigurationLimits.HARD_FILES.toLong(),
        )
        bounded(
            property = ::maxEnvironmentOverrides,
            value = maxEnvironmentOverrides.toLong(),
            ceiling = ConfigurationLimits.HARD_ENVIRONMENT_OVERRIDES.toLong(),
        )
        bounded(
            property = ::maxSchemaSteps,
            value = maxSchemaSteps,
            ceiling = ConfigurationLimits.HARD_SCHEMA_STEPS,
        )
    }

    private fun ValidationScope.bounded(property: KProperty<*>, value: Long, ceiling: Long) {
        if (value in 1..ceiling) return
        fail(property, "must lie between 1 and $ceiling, but was $value", ConfigurationViolationCodes.INVALID_LIMIT)
    }

    override fun equals(other: Any?): Boolean = other is ConfigLimits && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String =
        "ConfigLimits(text=$maxTextLength, depth=$maxDepth, nodes=$maxNodes, includes=$maxIncludes, " +
            "includeDepth=$maxIncludeDepth, files=$maxFiles, environmentOverrides=$maxEnvironmentOverrides, " +
            "schemaSteps=$maxSchemaSteps)"

    /**
     * The default limits.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The `MAX_*` values of [ConfigurationLimits].
         *
         * @since 1.0.0
         */
        public val Default: ConfigLimits = ConfigLimitsBuilder().build()
    }
}
