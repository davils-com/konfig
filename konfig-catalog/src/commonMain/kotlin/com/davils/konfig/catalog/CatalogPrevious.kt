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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableMap

/**
 * What an earlier export left: the text of its `versions.lock` and the schemas of the versions it froze, which
 * [ConfigCatalog.plan] decides the new versions against.
 *
 * Only the schema of the highest locked version of each entry is read; it must have the SHA-256 the lock names for
 * it. Without a schema, the plan still refuses a lowered version, an edited version and a raised version without a
 * migration, but cannot tell a breaking change. [previousCatalog] reads both from a directory of a file system.
 *
 * @property lock the text of `versions.lock`, or `null` if there is none yet, as for the first export.
 * @param schemas the texts of earlier schemas by their path, such as `server/v1/server.schema.json` from
 * [CatalogPaths.schemaOf]; at most [CatalogLimits.MAX_PREVIOUS_SCHEMAS].
 * @throws IllegalArgumentException if [schemas] holds more than [CatalogLimits.MAX_PREVIOUS_SCHEMAS] texts.
 * @since 1.0.0
 */
public class CatalogPrevious(public val lock: String? = null, schemas: Map<String, String> = emptyMap()) {
    init {
        require(schemas.size <= CatalogLimits.MAX_PREVIOUS_SCHEMAS) {
            "At most ${CatalogLimits.MAX_PREVIOUS_SCHEMAS} previous schemas are taken"
        }
    }

    /**
     * The texts of earlier schemas by their path.
     *
     * @since 1.0.0
     */
    public val schemas: Map<String, String> = schemas.immutableMap()

    private val facts: List<Any?> get() = listOf(lock, schemas)

    override fun equals(other: Any?): Boolean = other is CatalogPrevious && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    /**
     * Returns whether there is a lock and how many schemas there are, never a text.
     *
     * @return the description.
     * @since 1.0.0
     */
    override fun toString(): String = "CatalogPrevious(hasLock=${lock != null}, schemas=${schemas.size})"

    /**
     * Holds [NONE].
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * Nothing exported before: the first export of a catalog.
         *
         * @since 1.0.0
         */
        public val NONE: CatalogPrevious = CatalogPrevious()
    }
}
