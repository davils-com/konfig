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

package com.davils.konfig.catalog

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The codes the validation of a [CatalogBuilder], the reading of a `versions.lock` and the decisions of an
 * [ExportPlan] report.
 *
 * Every code is a stable name in the `konfig.catalog` namespace. No violation and no problem shows the
 * refused text.
 *
 * @since 1.0.0
 */
public object CatalogViolationCodes {
    /**
     * The application is no lower-case kebab name such as `inventory` of at most
     * [CatalogLimits.MAX_APPLICATION_LENGTH] characters.
     *
     * @since 1.0.0
     */
    public val INVALID_APPLICATION: ViolationCode = ViolationCode("konfig.catalog.invalid-application")

    /**
     * The owner of an entry is no lower-case name such as `inventory` or `com.example.plugin` of at most
     * [CatalogLimits.MAX_OWNER_LENGTH] characters.
     *
     * @since 1.0.0
     */
    public val INVALID_OWNER: ViolationCode = ViolationCode("konfig.catalog.invalid-owner")

    /**
     * The location of an entry is empty, longer than [CatalogLimits.MAX_LOCATION_LENGTH] or holds a character that
     * cannot be shown as it is, such as a line break.
     *
     * @since 1.0.0
     */
    public val INVALID_LOCATION: ViolationCode = ViolationCode("konfig.catalog.invalid-location")

    /**
     * Two entries have the same id.
     *
     * @since 1.0.0
     */
    public val DUPLICATE_ENTRY: ViolationCode = ViolationCode("konfig.catalog.duplicate-entry")

    /**
     * The catalog declares more than [CatalogLimits.MAX_ENTRIES] entries.
     *
     * @since 1.0.0
     */
    public val TOO_MANY_ENTRIES: ViolationCode = ViolationCode("konfig.catalog.too-many-entries")

    /**
     * A retired id is no id of a configuration.
     *
     * @since 1.0.0
     */
    public val INVALID_RETIRED: ViolationCode = ViolationCode("konfig.catalog.invalid-retired")

    /**
     * The catalog retires more than [CatalogLimits.MAX_RETIRED] ids.
     *
     * @since 1.0.0
     */
    public val TOO_MANY_RETIRED: ViolationCode = ViolationCode("konfig.catalog.too-many-retired")

    /**
     * An id is retired and still has an entry.
     *
     * @since 1.0.0
     */
    public val RETIRED_ENTRY: ViolationCode = ViolationCode("konfig.catalog.retired-entry")

    /**
     * The `versions.lock` is larger than [CatalogLimits.MAX_LOCK_SIZE].
     *
     * @since 1.0.0
     */
    public val LOCK_TOO_LARGE: ViolationCode = ViolationCode("konfig.catalog.lock-too-large")

    /**
     * The `versions.lock` has more than [CatalogLimits.MAX_LOCK_LINES] lines.
     *
     * @since 1.0.0
     */
    public val LOCK_TOO_MANY_LINES: ViolationCode = ViolationCode("konfig.catalog.lock-too-many-lines")

    /**
     * A line of the `versions.lock` is longer than [CatalogLimits.MAX_LOCK_LINE_LENGTH].
     *
     * @since 1.0.0
     */
    public val LOCK_LINE_TOO_LONG: ViolationCode = ViolationCode("konfig.catalog.lock-line-too-long")

    /**
     * The `versions.lock` does not start with the line `format 1`, or names a format this version cannot read.
     *
     * @since 1.0.0
     */
    public val LOCK_UNKNOWN_FORMAT: ViolationCode = ViolationCode("konfig.catalog.lock-unknown-format")

    /**
     * A line of the `versions.lock` is no comment and not of the form `<id> <version> <sha256>`.
     *
     * @since 1.0.0
     */
    public val LOCK_MALFORMED_LINE: ViolationCode = ViolationCode("konfig.catalog.lock-malformed-line")

    /**
     * A line of the `versions.lock` names no valid id of a configuration.
     *
     * @since 1.0.0
     */
    public val LOCK_INVALID_ID: ViolationCode = ViolationCode("konfig.catalog.lock-invalid-id")

    /**
     * A line of the `versions.lock` names no valid version: a decimal number without leading zeros between 1 and
     * [com.davils.konfig.core.ConfigurationLimits.MAX_VERSION].
     *
     * @since 1.0.0
     */
    public val LOCK_INVALID_VERSION: ViolationCode = ViolationCode("konfig.catalog.lock-invalid-version")

    /**
     * A line of the `versions.lock` holds no SHA-256 of 64 lower-case hexadecimal digits.
     *
     * @since 1.0.0
     */
    public val LOCK_INVALID_HASH: ViolationCode = ViolationCode("konfig.catalog.lock-invalid-hash")

    /**
     * The `versions.lock` names a version of an id twice.
     *
     * @since 1.0.0
     */
    public val LOCK_DUPLICATE_VERSION: ViolationCode =
        ViolationCode("konfig.catalog.lock-duplicate-version")

    /**
     * The `versions.lock` has more than [CatalogLimits.MAX_LOCK_PROBLEMS] problems; reading stopped.
     *
     * @since 1.0.0
     */
    public val LOCK_TOO_MANY_PROBLEMS: ViolationCode =
        ViolationCode("konfig.catalog.lock-too-many-problems")

    /**
     * See [RefusalReason.VersionLowered].
     *
     * @since 1.0.0
     */
    public val VERSION_LOWERED: ViolationCode = ViolationCode("konfig.catalog.version-lowered")

    /**
     * See [RefusalReason.FrozenVersionChanged].
     *
     * @since 1.0.0
     */
    public val FROZEN_VERSION_CHANGED: ViolationCode =
        ViolationCode("konfig.catalog.frozen-version-changed")

    /**
     * See [RefusalReason.MissingMigration].
     *
     * @since 1.0.0
     */
    public val MISSING_MIGRATION: ViolationCode = ViolationCode("konfig.catalog.missing-migration")

    /**
     * See [RefusalReason.BreakingChange].
     *
     * @since 1.0.0
     */
    public val BREAKING_CHANGE: ViolationCode = ViolationCode("konfig.catalog.breaking-change")

    /**
     * See [RefusalReason.RequiresMigration].
     *
     * @since 1.0.0
     */
    public val REQUIRES_MIGRATION: ViolationCode = ViolationCode("konfig.catalog.requires-migration")

    /**
     * See [RefusalReason.DefaultsUnwritable].
     *
     * @since 1.0.0
     */
    public val DEFAULTS_UNWRITABLE: ViolationCode = ViolationCode("konfig.catalog.defaults-unwritable")

    /**
     * See [RefusalReason.EntryRemoved].
     *
     * @since 1.0.0
     */
    public val ENTRY_REMOVED: ViolationCode = ViolationCode("konfig.catalog.entry-removed")

    /**
     * See [RefusalReason.PreviousSchemaChanged].
     *
     * @since 1.0.0
     */
    public val PREVIOUS_SCHEMA_CHANGED: ViolationCode =
        ViolationCode("konfig.catalog.previous-schema-changed")

    /**
     * See [RefusalReason.PreviousSchemaUnreadable].
     *
     * @since 1.0.0
     */
    public val PREVIOUS_SCHEMA_UNREADABLE: ViolationCode =
        ViolationCode("konfig.catalog.previous-schema-unreadable")
}
