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

package com.davils.konfig.catalog.internal

import com.davils.kaml.schema.model.JsonSchemaNode
import com.davils.kaml.schema.model.JsonSchemaObject
import com.davils.kaml.schema.model.JsonSchemaParsing
import com.davils.konfig.catalog.CatalogDecision
import com.davils.konfig.catalog.CatalogLimits
import com.davils.konfig.catalog.CatalogPaths
import com.davils.konfig.catalog.CatalogPrevious
import com.davils.konfig.catalog.CatalogRefusal
import com.davils.konfig.catalog.ConfigCatalog
import com.davils.konfig.catalog.RefusalReason
import com.davils.konfig.core.compatibility.Compatibility
import com.davils.konfig.core.compatibility.SchemaCompatibility
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.OrderedSet

internal class Decisions(private val lock: LockReading, private val previous: CatalogPrevious) {
    fun decided(rendered: RenderedEntry): CatalogDecision {
        val highest = lock.highestOf(rendered.id)
        val unwritable = CatalogRefusal(RefusalReason.DefaultsUnwritable, rendered.version)
        val assessment = assessedOf(rendered, highest)
        val refusals = listOfNotNull(unwritable.takeIf { rendered.isUnwritable }) + assessment.refusals
        val refused = CatalogDecision.Refused(
            id = rendered.id,
            version = rendered.version,
            locked = highest,
            refusals = refusals,
        )
        val accepted = CatalogDecision.Accepted(
            id = rendered.id,
            version = rendered.version,
            locked = highest,
            changes = assessment.changes,
        )
        return refused.takeIf { refusals.isNotEmpty() } ?: accepted
    }

    private fun assessedOf(rendered: RenderedEntry, highest: Int?): Comparison {
        if (highest == null) return Comparison.NONE
        return assessed(rendered, highest)
    }

    private fun assessed(rendered: RenderedEntry, highest: Int): Comparison {
        val version = rendered.version
        val lockedHash = lock.hashOf(rendered.id, version)
        val isUnchanged = lockedHash == rendered.hash
        val migrations = rendered.entry.definition.migrations
        val hasMigration = version > highest && migrations.canReach(from = highest, to = version)
        val comparison = when (version >= highest && !isUnchanged) {
            true -> comparisonOf(rendered = rendered, highest = highest, hasMigration = hasMigration)
            false -> Comparison.NONE
        }
        val refusals = listOfNotNull(
            CatalogRefusal(RefusalReason.VersionLowered, highest).takeIf { version < highest },
            CatalogRefusal(RefusalReason.FrozenVersionChanged, version).takeIf { lockedHash != null && !isUnchanged },
            CatalogRefusal(RefusalReason.MissingMigration, highest).takeIf { version > highest && !hasMigration },
        )
        return Comparison(refusals + comparison.refusals, comparison.changes)
    }

    fun removed(catalog: ConfigCatalog): List<CatalogDecision> {
        val kept = OrderedSet(catalog.entries.map { entry -> entry.id } + catalog.retired)
        val gone = lock.versions.entries.filter { (id, _) -> id !in kept }
        return gone.map { (id, hashes) ->
            val highest = hashes.keys.max()
            val refusal = CatalogRefusal(RefusalReason.EntryRemoved, highest)
            CatalogDecision.Refused(id = id, version = highest, locked = highest, refusals = listOf(refusal))
        }
    }

    private fun comparisonOf(rendered: RenderedEntry, highest: Int, hasMigration: Boolean): Comparison {
        val text = previous.schemas[CatalogPaths.schemaOf(rendered.id, highest)] ?: return Comparison.NONE
        val parsed = schemaOf(text).takeIf { text.length <= CatalogLimits.MAX_SCHEMA_SIZE }
        val reason = problemOf(old = parsed, id = rendered.id, highest = highest)
        val old = parsed.takeIf { reason == null }
        val compared = old?.let { schema ->
            compared(rendered = rendered, highest = highest, old = schema, hasMigration = hasMigration)
        }
        val refusal = CatalogRefusal(reason ?: RefusalReason.PreviousSchemaChanged, highest)
        return compared ?: Comparison(listOf(refusal), emptyList())
    }

    private fun problemOf(old: JsonSchemaObject?, id: String, highest: Int): RefusalReason? {
        if (old == null) return RefusalReason.PreviousSchemaUnreadable
        val isChanged = SchemaNormalization.hashOf(old.toYaml()) != lock.hashOf(id, highest)
        return RefusalReason.PreviousSchemaChanged.takeIf { isChanged }
    }

    private fun schemaOf(text: String): JsonSchemaObject? {
        val parsing = JsonSchemaNode.parse(text) as? JsonSchemaParsing.Parsed
        return parsing?.schema as? JsonSchemaObject
    }

    private fun compared(
        rendered: RenderedEntry,
        highest: Int,
        old: JsonSchemaObject,
        hasMigration: Boolean,
    ): Comparison {
        val new = rendered.schema
        val comparison = SchemaCompatibility.compare(old = old, new = new, hasMigration = hasMigration)
        val changes = comparison.changes
        val breaking = changes.filter { change -> change.kind.compatibility == Compatibility.Breaking }
        val migrating = changes.filter { change -> change.kind.compatibility == Compatibility.RequiresMigration }
        val isBreaking = breaking.isNotEmpty() || comparison.isTruncated
        val isUnraised = rendered.version == highest && migrating.isNotEmpty()
        val refusals = listOfNotNull(
            CatalogRefusal(RefusalReason.BreakingChange, highest, breaking).takeIf { isBreaking },
            CatalogRefusal(RefusalReason.RequiresMigration, highest, migrating).takeIf { isUnraised },
        )
        return Comparison(refusals, changes)
    }
}
