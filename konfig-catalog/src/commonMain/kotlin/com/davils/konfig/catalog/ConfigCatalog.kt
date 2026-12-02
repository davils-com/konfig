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

import com.davils.konfig.catalog.internal.Names
import com.davils.konfig.catalog.internal.Planning
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.OrderedSet
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

/**
 * The configurations of an application, declared with [catalog]: what [plan] exports and decides on.
 *
 * A catalog is immutable and safe to share. It does no I/O; [plan] renders the files in memory, and
 * [ExportPlan.write] hands them to a [CatalogTarget].
 *
 * @property application the name of the application.
 * @since 1.0.0
 */
public class ConfigCatalog internal constructor(
    public val application: String,
    entries: List<CatalogEntry<*>>,
    retired: List<String>,
    private val isEntryOverflow: Boolean,
    private val isRetiredOverflow: Boolean,
) : Validatable {
    /**
     * The entries in the order they were declared.
     *
     * @since 1.0.0
     */
    public val entries: List<CatalogEntry<*>> = entries.immutableList()

    /**
     * The retired ids in the order they were declared.
     *
     * @since 1.0.0
     */
    public val retired: List<String> = retired.immutableList()

    /**
     * Renders the files of the catalog and decides every current version against [previous].
     *
     * A configuration without a locked version is accepted. Otherwise its version is refused when it is lower than
     * the highest locked one, when it is locked with another schema, when it was raised without a migration from
     * the highest locked one, or when the previous schema shows a breaking change or, without a raised version, a
     * change that needs a migration. An id of the lock without an entry is refused unless it is retired. A lock
     * that cannot be read refuses the whole plan with its problems and no decisions.
     *
     * @param previous what the earlier export left; [CatalogPrevious.NONE] by default, for the first export.
     * @return the plan with its decisions and its files.
     * @since 1.0.0
     */
    public fun plan(previous: CatalogPrevious = CatalogPrevious.NONE): ExportPlan = Planning(this, previous).plan()

    override fun ValidationScope.validate() {
        if (!Names.APPLICATION.matches(application)) {
            fail(
                ::application,
                "must be a lower-case kebab name such as inventory",
                CatalogViolationCodes.INVALID_APPLICATION,
            )
        }
        if (isEntryOverflow) {
            fail(
                ::entries,
                "must hold at most ${CatalogLimits.MAX_ENTRIES} entries",
                CatalogViolationCodes.TOO_MANY_ENTRIES,
            )
        }
        if (isRetiredOverflow) {
            fail(
                ::retired,
                "must hold at most ${CatalogLimits.MAX_RETIRED} ids",
                CatalogViolationCodes.TOO_MANY_RETIRED,
            )
        }
        val ids = OrderedSet<String>()
        each(::entries, entries) { entry -> validateEntry(entry, ids) }
        each(::retired, retired) { id -> validateRetired(id, ids) }
    }

    private fun ValidationScope.validateEntry(entry: CatalogEntry<*>, ids: OrderedSet<String>) {
        if (!ids.add(entry.id)) fail("repeats the id of an earlier entry", CatalogViolationCodes.DUPLICATE_ENTRY)
        val owner = entry.owner
        if (owner != null && !Names.OWNER.matches(owner)) {
            fail(
                "has an owner that is no lower-case name such as com.example.plugin",
                CatalogViolationCodes.INVALID_OWNER,
            )
        }
        if (!isShowable(entry.location)) {
            fail("has a location that is empty, too long or not printable", CatalogViolationCodes.INVALID_LOCATION)
        }
    }

    private fun ValidationScope.validateRetired(id: String, ids: OrderedSet<String>) {
        if (!Names.ID.matches(id)) fail("is no id of a configuration", CatalogViolationCodes.INVALID_RETIRED)
        if (id in ids) fail("still has an entry", CatalogViolationCodes.RETIRED_ENTRY)
    }

    private fun isShowable(location: String): Boolean {
        val isBounded = location.length in 1..CatalogLimits.MAX_LOCATION_LENGTH
        return isBounded && SafeText.text(location, CatalogLimits.MAX_LOCATION_LENGTH) == location
    }

    /**
     * Returns the application and the number of entries.
     *
     * @return the description.
     * @since 1.0.0
     */
    override fun toString(): String = "ConfigCatalog($application, entries=${entries.size}, retired=${retired.size})"
}
