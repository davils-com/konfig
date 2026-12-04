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

package com.davils.konfig.core

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The upper bounds that a configuration, its texts, its layers, its overrides and its secrets are held to.
 *
 * Every limit is checked before work that grows with the input. A text, a layer or an override beyond a limit is
 * refused and reported once, never truncated silently. The `MAX_*` values that a definition may change through
 * `limits { }` are its defaults; the matching `HARD_*` values are the ceilings no definition can raise them above.
 *
 * @since 1.0.0
 */
public object ConfigurationLimits {
    /**
     * The longest id of a definition, such as `server`.
     *
     * @since 1.0.0
     */
    public const val MAX_ID_LENGTH: Int = 64

    /**
     * The highest version a definition may declare.
     *
     * @since 1.0.0
     */
    public const val MAX_VERSION: Int = 65_535

    /**
     * The most migrations of one definition and so the most steps one migration may take.
     *
     * @since 1.0.0
     */
    public const val MAX_MIGRATION_STEPS: Int = 256

    /**
     * The default longest configuration text in UTF-16 code units, checked before the text is parsed.
     *
     * @since 1.0.0
     */
    public const val MAX_TEXT_LENGTH: Int = 1_048_576

    /**
     * The ceiling of the longest configuration text.
     *
     * @since 1.0.0
     */
    public const val HARD_TEXT_LENGTH: Int = 16_777_216

    /**
     * The default deepest nesting of a configuration text.
     *
     * @since 1.0.0
     */
    public const val MAX_DEPTH: Int = 64

    /**
     * The ceiling of the deepest nesting.
     *
     * @since 1.0.0
     */
    public const val HARD_DEPTH: Int = 256

    /**
     * The default most nodes of one configuration text.
     *
     * @since 1.0.0
     */
    public const val MAX_NODES: Long = 100_000L

    /**
     * The ceiling of the most nodes.
     *
     * @since 1.0.0
     */
    public const val HARD_NODES: Long = 10_000_000L

    /**
     * The default most includes that one configuration text names in `$include`.
     *
     * @since 1.0.0
     */
    public const val MAX_INCLUDES: Int = 16

    /**
     * The ceiling of the most includes of one text.
     *
     * @since 1.0.0
     */
    public const val HARD_INCLUDES: Int = 256

    /**
     * The default deepest chain of includes that a store follows.
     *
     * @since 1.0.0
     */
    public const val MAX_INCLUDE_DEPTH: Int = 8

    /**
     * The ceiling of the deepest chain of includes.
     *
     * @since 1.0.0
     */
    public const val HARD_INCLUDE_DEPTH: Int = 32

    /**
     * The default most texts, such as files, that make up one configuration.
     *
     * @since 1.0.0
     */
    public const val MAX_FILES: Int = 64

    /**
     * The ceiling of the most texts of one configuration.
     *
     * @since 1.0.0
     */
    public const val HARD_FILES: Int = 1_024

    /**
     * The default most environment variables with the prefix of a configuration that are read as overrides.
     *
     * @since 1.0.0
     */
    public const val MAX_ENVIRONMENT_OVERRIDES: Int = 256

    /**
     * The ceiling of the most environment overrides.
     *
     * @since 1.0.0
     */
    public const val HARD_ENVIRONMENT_OVERRIDES: Int = 4_096

    /**
     * The highest index of a list that an environment variable or an override reaches, such as `0` in
     * `APP_SERVERS__0__HOST`.
     *
     * @since 1.0.0
     */
    public const val MAX_OVERRIDE_INDEX: Int = 1_023

    /**
     * The most overrides one resolution takes from the application.
     *
     * @since 1.0.0
     */
    public const val MAX_OVERRIDES: Int = 256

    /**
     * The most layers one resolution merges: the files, the overrides from the environment and the overrides.
     *
     * @since 1.0.0
     */
    public const val MAX_LAYERS: Int = HARD_FILES + HARD_ENVIRONMENT_OVERRIDES + MAX_OVERRIDES

    /**
     * The default most steps the JSON Schema of a definition may take to validate one configuration; a validation
     * that needs more is undecided and rejects the configuration.
     *
     * @since 1.0.0
     */
    public const val MAX_SCHEMA_STEPS: Long = 1_000_000L

    /**
     * The ceiling of the most steps of a validation by the JSON Schema.
     *
     * @since 1.0.0
     */
    public const val HARD_SCHEMA_STEPS: Long = 100_000_000L

    /**
     * The deepest nesting of two JSON Schemas that a comparison of their compatibility follows; deeper changes are
     * not compared and the comparison counts as truncated.
     *
     * @since 1.0.0
     */
    public const val MAX_SCHEMA_DEPTH: Int = 64

    /**
     * The most changes a comparison of two JSON Schemas lists; further changes truncate the comparison.
     *
     * @since 1.0.0
     */
    public const val MAX_SCHEMA_CHANGES: Int = 1_024

    /**
     * The longest prefix of the environment variables of a configuration, such as `APP`.
     *
     * @since 1.0.0
     */
    public const val MAX_PREFIX_LENGTH: Int = 64

    /**
     * The longest JSON pointer in its text form that a configuration reads, such as the `at` of an include.
     *
     * @since 1.0.0
     */
    public const val MAX_POINTER_LENGTH: Int = 1_024

    /**
     * The most diagnostics of one kind, such as unknown keys, that one resolution reports; further ones are summed
     * up in one diagnostic.
     *
     * @since 1.0.0
     */
    public const val MAX_DIAGNOSTICS: Int = 256

    /**
     * The most keys suggested for one unknown key.
     *
     * @since 1.0.0
     */
    public const val MAX_SUGGESTIONS: Int = 3

    /**
     * The most secret references one resolution resolves.
     *
     * @since 1.0.0
     */
    public const val MAX_SECRET_REFERENCES: Int = 256

    /**
     * The longest secret reference, such as `${env:DATABASE_PASSWORD}`.
     *
     * @since 1.0.0
     */
    public const val MAX_REFERENCE_LENGTH: Int = 512

    /**
     * The most secret resolvers of one resolver.
     *
     * @since 1.0.0
     */
    public const val MAX_SECRET_RESOLVERS: Int = 16

    /**
     * The longest name of a scope or a profile.
     *
     * @since 1.0.0
     */
    public const val MAX_NAME_LENGTH: Int = 64

    /**
     * The deepest nesting of objects and arrays in a merge patch a control plane pushes, counting the patch itself
     * as the first level.
     *
     * @since 1.1.0
     */
    public const val MAX_REMOTE_DEPTH: Int = 16

    /**
     * The most members of objects and items of arrays that a merge patch a control plane pushes holds altogether.
     *
     * @since 1.1.0
     */
    public const val MAX_REMOTE_KEYS: Int = 1_024

    /**
     * The most bytes in UTF-8 that the keys and the scalar values of a merge patch a control plane pushes hold
     * altogether.
     *
     * @since 1.1.0
     */
    public const val MAX_REMOTE_BYTES: Int = 65_536

    /**
     * How long a secret resolver may take for one reference by default.
     *
     * @since 1.0.0
     */
    public val DEFAULT_SECRET_TIMEOUT: Duration = 5.seconds

    /**
     * The longest a secret resolver may be given for one reference.
     *
     * @since 1.0.0
     */
    public val MAX_SECRET_TIMEOUT: Duration = 60.seconds
}
