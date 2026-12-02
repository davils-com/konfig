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

package com.davils.konfig.catalog

import com.davils.konfig.core.compatibility.SchemaChange
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * Whether an [ExportPlan] takes the current version of one configuration, decided against the `versions.lock` of the
 * previous export.
 *
 * @since 1.0.0
 */
public sealed interface CatalogDecision {
    /**
     * The id of the configuration.
     *
     * @since 1.0.0
     */
    public val id: String

    /**
     * The version of the entry, or for [RefusalReason.EntryRemoved] the highest locked version.
     *
     * @since 1.0.0
     */
    public val version: Int

    /**
     * The highest version of the id in the `versions.lock`, or `null` for a configuration exported the first time.
     *
     * @since 1.0.0
     */
    public val locked: Int?

    private companion object {
        const val NOTHING_LOCKED: String = "none"
    }

    /**
     * The version is taken.
     *
     * @property id see [CatalogDecision.id].
     * @property version see [CatalogDecision.version].
     * @property locked see [CatalogDecision.locked].
     * @param changes see [Accepted.changes].
     * @since 1.0.0
     */
    public class Accepted internal constructor(
        override val id: String,
        override val version: Int,
        override val locked: Int?,
        changes: List<SchemaChange>,
    ) : CatalogDecision {
        /**
         * The compatible changes against the schema of the highest locked version, such as a new property or a
         * changed default; empty without a previous schema or for an unchanged version.
         *
         * @since 1.0.0
         */
        public val changes: List<SchemaChange> = changes.immutableList()

        private val facts: List<Any?> get() = listOf(id, version, locked, changes)

        override fun equals(other: Any?): Boolean = other is Accepted && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Accepted($id, version=$version, locked=${locked ?: NOTHING_LOCKED})"
    }

    /**
     * The version is refused, and with it the whole plan.
     *
     * @property id see [CatalogDecision.id].
     * @property version see [CatalogDecision.version].
     * @property locked see [CatalogDecision.locked].
     * @param refusals see [Refused.refusals].
     * @since 1.0.0
     */
    public class Refused internal constructor(
        override val id: String,
        override val version: Int,
        override val locked: Int?,
        refusals: List<CatalogRefusal>,
    ) : CatalogDecision {
        /**
         * Every reason, never empty.
         *
         * @since 1.0.0
         */
        public val refusals: List<CatalogRefusal> = refusals.immutableList()

        /**
         * The reasons of [refusals] in their order.
         *
         * @since 1.0.0
         */
        public val reasons: List<RefusalReason> get() = refusals.map(CatalogRefusal::reason)

        private val facts: List<Any?> get() = listOf(id, version, locked, refusals)

        override fun equals(other: Any?): Boolean = other is Refused && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Refused($id, version=$version, locked=${locked ?: NOTHING_LOCKED}, $reasons)"
    }
}
