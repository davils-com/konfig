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
 * Why an [ExportPlan] refuses an entry of a catalog.
 *
 * @property code the stable code of the reason.
 * @property message a constant sentence that explains the reason; it never shows input.
 * @since 1.0.0
 */
public enum class RefusalReason(public val code: ViolationCode, public val message: String) {
    /**
     * The version of the definition is lower than the highest version in the `versions.lock`.
     *
     * @since 1.0.0
     */
    VersionLowered(
        CatalogViolationCodes.VERSION_LOWERED,
        "The version is lower than the highest version in the lock",
    ),

    /**
     * The version of the definition is in the `versions.lock` with another schema: a released version was edited.
     * Every change of the schema that affects validation or stored values, `default` included, needs a new version;
     * a change of the annotations `description`, `title`, `examples`, `${'$'}comment` and `deprecated` does not.
     *
     * @since 1.0.0
     */
    FrozenVersionChanged(
        CatalogViolationCodes.FROZEN_VERSION_CHANGED,
        "The schema of a version in the lock was changed; a changed schema needs a new version",
    ),

    /**
     * The version was raised, but no migration leads from the highest version in the `versions.lock` to it.
     *
     * @since 1.0.0
     */
    MissingMigration(
        CatalogViolationCodes.MISSING_MIGRATION,
        "No migration leads from the highest version in the lock to the new version",
    ),

    /**
     * The schema changed in a way no migration can make safe, such as a property that no longer holds secrets, or
     * the comparison was cut short at its limits.
     *
     * @since 1.0.0
     */
    BreakingChange(
        CatalogViolationCodes.BREAKING_CHANGE,
        "The schema changed in a way no migration can make safe",
    ),

    /**
     * The schema changed in a way that needs a migration, but the version was not raised.
     *
     * @since 1.0.0
     */
    RequiresMigration(
        CatalogViolationCodes.REQUIRES_MIGRATION,
        "The schema changed in a way that needs a migration, but the version was not raised",
    ),

    /**
     * The defaults of the entry cannot be written as a YAML template, such as a text with a lone surrogate or a
     * template longer than the longest text of the definition.
     *
     * @since 1.0.0
     */
    DefaultsUnwritable(
        CatalogViolationCodes.DEFAULTS_UNWRITABLE,
        "The defaults cannot be written as a template",
    ),

    /**
     * An id of the `versions.lock` has no entry and is not retired.
     *
     * @since 1.0.0
     */
    EntryRemoved(
        CatalogViolationCodes.ENTRY_REMOVED,
        "A configuration of the lock has no entry and is not retired",
    ),

    /**
     * The previous schema handed in does not have the SHA-256 the `versions.lock` names for it.
     *
     * @since 1.0.0
     */
    PreviousSchemaChanged(
        CatalogViolationCodes.PREVIOUS_SCHEMA_CHANGED,
        "The previous schema does not match its hash in the lock",
    ),

    /**
     * The previous schema handed in is longer than [CatalogLimits.MAX_SCHEMA_SIZE] or no schema object.
     *
     * @since 1.0.0
     */
    PreviousSchemaUnreadable(
        CatalogViolationCodes.PREVIOUS_SCHEMA_UNREADABLE,
        "The previous schema is too large or no schema",
    ),
}
