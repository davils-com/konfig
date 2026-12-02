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

package com.davils.konfig.core.compatibility

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * The result of [SchemaCompatibility.compare]: every change and the compatibility they add up to.
 *
 * @property hasMigration whether a migration leads from the older version to the newer one.
 * @property isTruncated whether the comparison stopped at [com.davils.konfig.core.ConfigurationLimits.MAX_SCHEMA_DEPTH]
 * or [com.davils.konfig.core.ConfigurationLimits.MAX_SCHEMA_CHANGES]; a truncated comparison is
 * [Compatibility.Breaking], because what was not compared cannot be vouched for.
 * @since 1.0.0
 */
public class SchemaComparison internal constructor(
    changes: List<SchemaChange>,
    public val hasMigration: Boolean,
    public val isTruncated: Boolean,
) {
    /**
     * The changes in the order they were found.
     *
     * @since 1.0.0
     */
    public val changes: List<SchemaChange> = changes.immutableList()

    /**
     * The strictest compatibility of the changes: a change that needs a migration is [Compatibility.Breaking]
     * without one.
     *
     * @since 1.0.0
     */
    public val compatibility: Compatibility
        get() {
            val strictest = changes.maxOfOrNull { change -> change.kind.compatibility } ?: Compatibility.Compatible
            val isUnmigrated = strictest == Compatibility.RequiresMigration && !hasMigration
            return Compatibility.Breaking.takeIf { isTruncated || isUnmigrated } ?: strictest
        }

    override fun toString(): String =
        "SchemaComparison($compatibility, changes=${changes.size}, isTruncated=$isTruncated)"
}
