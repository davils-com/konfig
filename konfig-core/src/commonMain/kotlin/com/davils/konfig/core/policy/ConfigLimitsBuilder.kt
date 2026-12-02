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

import com.davils.konfig.core.ConfigurationLimits
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Declares the [ConfigLimits] of a definition inside `limits { }`. Every limit lies between 1 and its `HARD_*`
 * ceiling in [ConfigurationLimits].
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ConfigLimitsBuilder internal constructor() : ValidatingBuilder<ConfigLimits>() {
    override val subject: String get() = "configuration limits"

    /**
     * The longest text in UTF-16 code units; [ConfigurationLimits.MAX_TEXT_LENGTH] by default.
     *
     * @since 1.0.0
     */
    public var maxTextLength: Int = ConfigurationLimits.MAX_TEXT_LENGTH

    /**
     * The deepest nesting of a text; [ConfigurationLimits.MAX_DEPTH] by default.
     *
     * @since 1.0.0
     */
    public var maxDepth: Int = ConfigurationLimits.MAX_DEPTH

    /**
     * The most nodes of a text; [ConfigurationLimits.MAX_NODES] by default.
     *
     * @since 1.0.0
     */
    public var maxNodes: Long = ConfigurationLimits.MAX_NODES

    /**
     * The most includes one text names; [ConfigurationLimits.MAX_INCLUDES] by default.
     *
     * @since 1.0.0
     */
    public var maxIncludes: Int = ConfigurationLimits.MAX_INCLUDES

    /**
     * The deepest chain of includes; [ConfigurationLimits.MAX_INCLUDE_DEPTH] by default.
     *
     * @since 1.0.0
     */
    public var maxIncludeDepth: Int = ConfigurationLimits.MAX_INCLUDE_DEPTH

    /**
     * The most texts of one configuration; [ConfigurationLimits.MAX_FILES] by default.
     *
     * @since 1.0.0
     */
    public var maxFiles: Int = ConfigurationLimits.MAX_FILES

    /**
     * The most environment overrides; [ConfigurationLimits.MAX_ENVIRONMENT_OVERRIDES] by default.
     *
     * @since 1.0.0
     */
    public var maxEnvironmentOverrides: Int = ConfigurationLimits.MAX_ENVIRONMENT_OVERRIDES

    /**
     * The most steps the JSON Schema may take to validate one configuration; [ConfigurationLimits.MAX_SCHEMA_STEPS]
     * by default.
     *
     * @since 1.0.0
     */
    public var maxSchemaSteps: Long = ConfigurationLimits.MAX_SCHEMA_STEPS

    override fun assemble(): ConfigLimits = ConfigLimits(
        maxTextLength = maxTextLength,
        maxDepth = maxDepth,
        maxNodes = maxNodes,
        maxIncludes = maxIncludes,
        maxIncludeDepth = maxIncludeDepth,
        maxFiles = maxFiles,
        maxEnvironmentOverrides = maxEnvironmentOverrides,
        maxSchemaSteps = maxSchemaSteps,
    )
}
