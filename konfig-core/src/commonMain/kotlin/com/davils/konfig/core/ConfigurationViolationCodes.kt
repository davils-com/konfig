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

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The codes of the violations of a definition and of the diagnostics of a configuration.
 *
 * Every code is a stable name in the `konfig` namespace. No violation and no diagnostic shows a value
 * of a configuration, because a value may be a secret.
 *
 * @since 1.0.0
 */
public object ConfigurationViolationCodes {
    /**
     * The id of a definition is no lower-case kebab name such as `server` of at most
     * [ConfigurationLimits.MAX_ID_LENGTH] characters.
     *
     * @since 1.0.0
     */
    public val INVALID_ID: ViolationCode = code("invalid-id")

    /**
     * The model of a definition is no class, so a text cannot hold it as a mapping.
     *
     * @since 1.0.0
     */
    public val INVALID_ROOT: ViolationCode = code("invalid-root")

    /**
     * A version is below 1, above [ConfigurationLimits.MAX_VERSION] or outside the versions a definition knows.
     *
     * @since 1.0.0
     */
    public val INVALID_VERSION: ViolationCode = code("invalid-version")

    /**
     * The migrations of a definition do not lead from the oldest version to the current one step by step.
     *
     * @since 1.0.0
     */
    public val INVALID_MIGRATION: ViolationCode = code("invalid-migration")

    /**
     * A limit is below 1 or above its ceiling.
     *
     * @since 1.0.0
     */
    public val INVALID_LIMIT: ViolationCode = code("invalid-limit")

    /**
     * Two properties of a definition map to the same environment variable; neither is read from the environment.
     *
     * @since 1.0.0
     */
    public val ENVIRONMENT_COLLISION: ViolationCode = code("environment-collision")

    /**
     * A resolver declares a timeout out of range, a scheme twice or more resolvers than allowed.
     *
     * @since 1.0.0
     */
    public val INVALID_RESOLVER: ViolationCode = code("invalid-resolver")

    /**
     * The JSON Schema of the model cannot be derived or compiled within the limits of a schema.
     *
     * @since 1.0.0
     */
    public val INVALID_SCHEMA: ViolationCode = code("invalid-schema")

    /**
     * The JSON Schema could not decide whether a value is valid, such as when its evaluation exceeded a limit; an
     * undecided value never counts as valid.
     *
     * @since 1.0.0
     */
    public val UNDECIDED: ViolationCode = code("undecided")

    /**
     * A comment of the model, such as of `@YamlComment`, holds a character that YAML cannot carry in a comment or
     * that would hide text from a reader, such as a control or a bidirectional override; reported with the pointer of
     * the property.
     *
     * @since 1.0.0
     */
    public val INVALID_COMMENT: ViolationCode = code("invalid-comment")

    /**
     * A value cannot be written as YAML, such as a text with a lone surrogate or one beyond the longest text; nothing
     * is written.
     *
     * @since 1.0.0
     */
    public val UNWRITABLE: ViolationCode = code("unwritable")

    /**
     * A text is no valid YAML.
     *
     * @since 1.0.0
     */
    public val SYNTAX: ViolationCode = code("syntax")

    /**
     * A text is longer, deeper or larger than the limits of its definition allow.
     *
     * @since 1.0.0
     */
    public val TOO_LARGE: ViolationCode = code("too-large")

    /**
     * A text holds something else than one mapping.
     *
     * @since 1.0.0
     */
    public val NOT_A_MAPPING: ViolationCode = code("not-a-mapping")

    /**
     * The `$version` of a text is no positive whole number.
     *
     * @since 1.0.0
     */
    public val VERSION: ViolationCode = code("version")

    /**
     * The `$include` of a text is malformed or names more includes than allowed.
     *
     * @since 1.0.0
     */
    public val INCLUDE: ViolationCode = code("include")

    /**
     * A value has another type than the model expects.
     *
     * @since 1.0.0
     */
    public val TYPE: ViolationCode = code("type")

    /**
     * A required value is missing.
     *
     * @since 1.0.0
     */
    public val MISSING: ViolationCode = code("missing")

    /**
     * A value is not allowed, such as an unknown constant of an enum or a number out of range.
     *
     * @since 1.0.0
     */
    public val INVALID: ViolationCode = code("invalid")

    /**
     * A key is not part of the model.
     *
     * @since 1.0.0
     */
    public val UNKNOWN: ViolationCode = code("unknown")

    /**
     * An override does not reach a place of the configuration, such as an index beyond the end of a list.
     *
     * @since 1.0.0
     */
    public val UNREACHABLE: ViolationCode = code("unreachable")

    /**
     * More values of one kind than a limit allows, such as environment overrides or secret references.
     *
     * @since 1.0.0
     */
    public val TOO_MANY: ViolationCode = code("too-many")

    /**
     * A secret reference could not be resolved.
     *
     * @since 1.0.0
     */
    public val UNRESOLVED_REFERENCE: ViolationCode = code("unresolved-reference")

    /**
     * A secret reference came from somewhere else than a configuration text, such as the environment.
     *
     * @since 1.0.0
     */
    public val UNTRUSTED_REFERENCE: ViolationCode = code("untrusted-reference")

    /**
     * A secret is stored in plain text instead of as a reference.
     *
     * @since 1.0.0
     */
    public val PLAINTEXT_SECRET: ViolationCode = code("plaintext-secret")

    /**
     * A migration failed, or no migration leads from one version to another.
     *
     * @since 1.0.0
     */
    public val MIGRATION_FAILED: ViolationCode = code("migration-failed")

    /**
     * A downgrade needs a migration that has no way back.
     *
     * @since 1.0.0
     */
    public val IRREVERSIBLE: ViolationCode = code("irreversible")

    /**
     * A migration moved values out of the fragment of a text included at a pointer.
     *
     * @since 1.0.0
     */
    public val MIGRATION_CROSSES_FRAGMENT: ViolationCode = code("migration-crosses-fragment")

    /**
     * No writable layer of the target scope can hold a planned value.
     *
     * @since 1.0.0
     */
    public val NO_TARGET: ViolationCode = code("no-target")

    /**
     * A layer pushed by a control plane sets a secret, which is never dynamic.
     *
     * @since 1.1.0
     */
    public val REMOTE_SECRET: ViolationCode = code("remote-secret")

    /**
     * A planned write changes a value that a layer of role
     * [Enforced][com.davils.konfig.core.layer.LayerRole.Enforced] sets.
     *
     * @since 2.1.0
     */
    public val ENFORCED: ViolationCode = code("enforced")

    private fun code(name: String): ViolationCode = ViolationCode("konfig.$name")
}
