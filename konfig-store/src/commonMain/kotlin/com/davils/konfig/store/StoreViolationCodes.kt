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

package com.davils.konfig.store

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The codes that the validation of the builders of a store and the diagnostics of its openings report.
 *
 * Every code is a stable name in the `konfig.store` namespace. No violation and no diagnostic shows a
 * value of a configuration.
 *
 * @since 1.0.0
 */
public object StoreViolationCodes {
    /**
     * A setting is missing or out of its range, such as a store without a storage or a negative debounce.
     *
     * @since 1.0.0
     */
    public val INVALID_SETTING: ViolationCode = code("invalid-setting")

    /**
     * A limit lies outside 1 and its `HARD_*` ceiling of [StoreLimits].
     *
     * @since 1.0.0
     */
    public val INVALID_LIMIT: ViolationCode = code("invalid-limit")

    /**
     * A resource name breaks the grammar of resources or is longer than [StoreLimits.MAX_RESOURCE_NAME_LENGTH].
     *
     * @since 1.0.0
     */
    public val INVALID_RESOURCE: ViolationCode = code("invalid-resource")

    /**
     * A scope is declared twice, or the scope to write to is not declared or read-only.
     *
     * @since 1.0.0
     */
    public val INVALID_SCOPE: ViolationCode = code("invalid-scope")

    /**
     * A profile is no lower-case kebab name or is activated twice.
     *
     * @since 1.0.0
     */
    public val INVALID_PROFILE: ViolationCode = code("invalid-profile")

    /**
     * The prefix of the environment is no upper snake case.
     *
     * @since 1.0.0
     */
    public val INVALID_PREFIX: ViolationCode = code("invalid-prefix")

    /**
     * A pointer cannot name the place of a configuration in a resource, which only mapping keys can.
     *
     * @since 1.0.0
     */
    public val INVALID_POINTER: ViolationCode = code("invalid-pointer")

    /**
     * The label of a backup or the name of an item is empty, too long or holds a character outside its grammar.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = code("invalid-name")

    /**
     * More scopes, profiles, overrides, resolvers, open configurations or items than the limits allow.
     *
     * @since 1.0.0
     */
    public val TOO_MANY: ViolationCode = code("too-many")

    /**
     * A resource is larger than the store reads.
     *
     * @since 1.0.0
     */
    public val TOO_LARGE: ViolationCode = code("too-large")

    /**
     * An include names a scheme that the opening does not allow, or a place outside the storage.
     *
     * @since 1.0.0
     */
    public val INCLUDE_DENIED: ViolationCode = code("include-denied")

    /**
     * An include closes a cycle.
     *
     * @since 1.0.0
     */
    public val INCLUDE_CYCLE: ViolationCode = code("include-cycle")

    /**
     * Includes nest deeper, or a configuration spans more resources, than its definition allows.
     *
     * @since 1.0.0
     */
    public val INCLUDE_LIMIT: ViolationCode = code("include-limit")

    /**
     * A resource that an include names without `optional: true` is missing.
     *
     * @since 1.0.0
     */
    public val INCLUDE_MISSING: ViolationCode = code("include-missing")

    /**
     * The journal of a write would be longer than [StoreLimits.MAX_JOURNAL_LENGTH]; the write was refused.
     *
     * @since 1.0.0
     */
    public val JOURNAL_TOO_LARGE: ViolationCode = code("journal-too-large")

    /**
     * The manifest of a history would be longer than [StoreLimits.MAX_MANIFEST_LENGTH], even without the snapshots
     * its retention may drop; the snapshot was refused.
     *
     * @since 1.0.0
     */
    public val MANIFEST_TOO_LARGE: ViolationCode = code("manifest-too-large")

    private fun code(name: String): ViolationCode = ViolationCode("konfig.store.$name")
}
