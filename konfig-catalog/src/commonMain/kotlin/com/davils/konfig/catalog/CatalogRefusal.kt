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
 * One reason an [ExportPlan] refuses an entry.
 *
 * @property reason why the entry is refused.
 * @property locked the version of the `versions.lock` the refusal is about: the highest locked version, or for
 * [RefusalReason.FrozenVersionChanged] the edited version and for [RefusalReason.DefaultsUnwritable] the version of
 * the entry.
 * @since 1.0.0
 */
public class CatalogRefusal internal constructor(
    public val reason: RefusalReason,
    public val locked: Int,
    changes: List<SchemaChange> = emptyList(),
) {
    /**
     * The changes of the schema behind [RefusalReason.BreakingChange] and [RefusalReason.RequiresMigration], empty
     * for every other reason.
     *
     * @since 1.0.0
     */
    public val changes: List<SchemaChange> = changes.immutableList()

    private val facts: List<Any> get() = listOf(reason, locked, changes)

    override fun equals(other: Any?): Boolean = other is CatalogRefusal && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String = "CatalogRefusal($reason, locked=$locked, changes=${changes.size})"
}
