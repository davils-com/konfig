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

package com.davils.konfig.store.internal

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.yamlMapping
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.change.ConfigChangeCause
import com.davils.konfig.core.document.ConfigTexts
import com.davils.konfig.core.document.TextRendering
import com.davils.konfig.core.layer.LayerRole
import com.davils.konfig.core.migration.MigrationOutcome
import com.davils.konfig.store.ConfigEvent
import com.davils.konfig.store.ConfigResult
import com.davils.konfig.store.StoreViolationCodes
import com.davils.konfig.store.history.ConfigSnapshot
import com.davils.konfig.store.storage.StorageFailure

private const val INVALID_LABEL: String = "The label is empty, too long or holds a control character"
private const val IRREVERSIBLE: String = "No reversible migration leads down to that version"

private const val STORAGE_READ_ONLY: String = "the storage is read-only"
private val EMPTY: YamlNode = yamlMapping(emptyList())

internal class Revisions<T>(private val live: Live<T>, private val writes: Writes<T>) {
    private val engine = live.engine
    private val context = live.context
    private val definition = live.definition

    fun labelRefusal(label: String): ConfigResult? =
        Refusals.rejected(StoreViolationCodes.INVALID_NAME, INVALID_LABEL).takeUnless { Labels.isValid(label) }

    fun downgradeRefusal(to: Int): ConfigResult? {
        val isReachable = to < definition.version && definition.migrations.canReach(from = definition.version, to = to)
        val refusal = Refusals.rejected(ConfigurationViolationCodes.IRREVERSIBLE, IRREVERSIBLE)
        return refusal.takeUnless { isReachable }?.let(writes::observed)
    }

    suspend fun backedUp(label: String): ConfigResult {
        val refusal = ConfigResult.ReadOnly(STORAGE_READ_ONLY).takeIf { context.storage.isReadOnly }
            ?: ConfigResult.Unchanged.takeUnless { context.configuration.history.isEnabled }
        if (refusal != null) return refusal
        val texts = live.state.units
            .distinctBy(LoadedUnit::resource)
            .map { unit -> unit.resource to unit.outer }
        return when (val backup = engine.writer.backup(texts, label, definition.version)) {
            is Attempt.Ok -> ConfigResult.Recorded(backup.value)
            is Attempt.Refused -> Outcomes.failedOf(backup.resource, backup.failure, context)
        }
    }

    suspend fun restored(snapshot: ConfigSnapshot): ConfigResult {
        val record = engine.history.find(snapshot.id) ?: return ConfigResult.Failed(null, StorageFailure.Corrupt)
        return when (val changes = changesOf(record)) {
            is Attempt.Ok -> restoredWith(changes.value, snapshot)
            is Attempt.Refused -> ConfigResult.Failed(changes.resource?.name, changes.failure)
        }
    }

    suspend fun downgraded(to: Int): ConfigResult {
        val units = live.state.units.filter { unit -> unit.isWritable && unit.document != null }
        val migrated = units.map { unit ->
            unit to definition.migrations.migrate(
                content = unit.content,
                from = definition.version,
                to = to,
                at = unit.layerAt,
            )
        }
        val failed = migrated.firstNotNullOfOrNull { [_, migration] -> migration as? MigrationOutcome.Failed }
        if (failed != null) return writes.observed(ConfigResult.Rejected(listOf(failed.diagnostic)))
        val renderings = migrated.map { [unit, migration] ->
            val content = (migration as MigrationOutcome.Migrated).content
            unit to ConfigTexts.rendering(
                definition = definition,
                document = unit.document,
                content = content,
                version = to,
            )
        }
        return downgradedWith(renderings, to)
    }

    private suspend fun downgradedWith(renderings: List<Pair<LoadedUnit, TextRendering>>, to: Int): ConfigResult {
        val refused = renderings.firstNotNullOfOrNull { [_, rendering] -> rendering as? TextRendering.Refused }
        if (refused != null) return writes.observed(ConfigResult.Rejected(listOf(refused.diagnostic)))
        val changes = renderings.map { [unit, rendering] ->
            val stored = unit.storedVersion ?: definition.version
            changeWith(unit, rendering.text).copy(migratedFrom = stored.takeUnless { found -> found == to })
        }
        val commit = engine.commit(changes = changes, cause = ConfigChangeCause.Downgraded, version = to)
        return writes.resultOf(commit) {
            live.isRetired = true
            ConfigResult.Applied(emptyList(), emptyList(), emptyList())
        }
    }

    suspend fun erased(): ConfigResult {
        val roots = live.state.units.filter { unit ->
            unit.role == LayerRole.Root && unit.isWritable && unit.outer != null
        }
        val changes = roots.map { unit ->
            val text = engine.preparation.textOf(unit, sectionText = null).takeUnless { unit.scope.at.isRoot }
            Change(resource = unit.resource, before = unit.stamp, beforeText = unit.outer, after = text)
        }
        return writes.written(changes, ConfigChangeCause.Reset) { applied -> applied }
    }

    suspend fun created(): ConfigResult {
        val target = live.targetOf(scope = null)
        val roots = live.state.units.filter { unit ->
            unit.role == LayerRole.Root && unit.scope.scope == target && unit.document == null
        }
        val rendering = ConfigTexts.rendering(definition = definition, document = null, content = EMPTY)
        if (rendering is TextRendering.Refused) {
            return writes.observed(ConfigResult.Rejected(listOf(rendering.diagnostic)))
        }
        val section = rendering.text
        val changes = roots.map { unit ->
            Change(
                resource = unit.resource,
                before = unit.stamp,
                beforeText = unit.outer,
                after = engine.preparation.textOf(unit, section),
            )
        }
        return writes.written(changes, ConfigChangeCause.Created) { applied -> applied }
    }

    private suspend fun changesOf(record: SnapshotRecord): Attempt<List<Change>> {
        val relevant = record.resources.mapNotNull { (resource, blob) ->
            val text = blob?.let { name -> engine.history.text(name) }
            val unit = live.state.units.firstOrNull { found -> found.resource.name == resource && found.isWritable }
            unit?.to(text)
        }
        val refused = relevant.firstNotNullOfOrNull { [_, text] -> text as? Attempt.Refused }
        if (refused != null) return refused
        val changes = relevant.map { [unit, text] -> changeOf(unit, text?.valueOrNull) }
        return Attempt.Ok(changes.distinctBy(Change::resource))
    }

    private suspend fun restoredWith(changes: List<Change>, snapshot: ConfigSnapshot): ConfigResult {
        val result = writes.written(changes, ConfigChangeCause.Restored) { applied -> applied }
        if (result is ConfigResult.Applied) {
            context.telemetry.emit(ConfigEvent.Restored(definition = definition.id, snapshot = snapshot.id))
        }
        return result
    }

    private fun changeWith(unit: LoadedUnit, section: String?): Change = Change(
        resource = unit.resource,
        before = unit.stamp,
        beforeText = unit.outer,
        after = engine.preparation.textOf(unit, section),
    )

    private fun changeOf(unit: LoadedUnit, text: String?): Change {
        val section = text?.let { found -> engine.preparation.sectionOf(found, unit) as? SectionRead.Found }
        val patched = engine.preparation.textOf(unit, section?.text)
        val restored = text.takeIf { unit.scope.at.isRoot } ?: patched.takeUnless { unit.scope.at.isRoot }
        return Change(resource = unit.resource, before = unit.stamp, beforeText = unit.outer, after = restored)
    }
}
