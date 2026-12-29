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

import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.change.ConfigChangeCause
import com.davils.konfig.core.document.ConfigDocuments
import com.davils.konfig.core.document.ConfigTemplates
import com.davils.konfig.core.document.DocumentParsing
import com.davils.konfig.core.plan.ConfigPlanner
import com.davils.konfig.core.plan.planner
import com.davils.konfig.core.resolve.ConfigResolver
import com.davils.konfig.core.resolve.resolver
import com.davils.konfig.store.ConfigEvent
import com.davils.konfig.store.OnCorrupt
import com.davils.konfig.store.OpeningOptions
import com.davils.konfig.store.ScopeOptions
import com.davils.konfig.store.storage.Resource

internal class Engine<T>(
    val context: StoreContext,
    val definition: ConfigDefinition<T>,
    private val defaults: T?,
    val options: OpeningOptions,
) {
    val resolver: ConfigResolver<T> = definition.resolver {
        defaults = this@Engine.defaults
        secretTimeout = context.configuration.secrets.timeout
        context.configuration.secrets.resolvers
            .forEach(::secrets)
    }

    val planner: ConfigPlanner<T> = definition.planner(options.isDefaultElided)

    val history: History = History(context, definition.id)

    val writer: Writer = Writer(context, definition.id, history)

    val preparation: Preparation<T> = preparationOf { _ -> true }

    suspend fun settled(): Prepared<T> {
        val first = preparation.prepare()
        val corrupt = when (first) {
            is Prepared.Refused -> first.loading as? Loading.Corrupt
            is Prepared.Ready -> null
        }
        val repairable = corrupt?.takeIf { found -> found.isWritable && !context.storage.isReadOnly }
        val isRepaired = repairable?.let { found -> repaired(found) } == true
        val prepared = preparation.takeIf { isRepaired }?.prepare() ?: first
        val ready = prepared as? Prepared.Ready<T>
        val writable = ready?.takeIf { found -> found.pending.isNotEmpty() && !context.storage.isReadOnly }
        return writable?.let { found -> written(found) } ?: prepared
    }

    suspend fun degraded(loading: Loading.Refusal): Prepared.Ready<T>? {
        val isAllowed = options.isDegradedAllowed && loading !is Loading.Unavailable
        if (!isAllowed) return null
        val attempts = listOf(ScopeOptions::isReadOnly, ScopeOptions::isEnforced)
        return attempts.firstNotNullOfOrNull { isUsed -> preparationOf(isUsed).prepare() as? Prepared.Ready<T> }
    }

    suspend fun commit(changes: List<Change>, cause: ConfigChangeCause, version: Int = definition.version): Commit {
        val commit = writer.write(changes, cause, definition.version)
        val outcome = outcomeOf(commit)
        context.telemetry.written(cause = cause.name, outcome = outcome)
        val written = ConfigEvent.Written(
            definition = definition.id,
            cause = cause,
            resources = changes.size,
            versions = VersionStep(from = VersionStep.originsOf(changes.map(Change::migratedFrom)), to = version),
        )
        val failure = (commit as? Commit.Failed)?.failure
        val event = written.takeIf { commit is Commit.Written } ?: ConfigEvent.WriteFailed(
            definition = definition.id,
            outcome = outcome,
            reasons = FailureReasons(failure = failure),
        )
        context.telemetry.emit(event)
        return commit
    }

    private fun preparationOf(isUsed: (ScopeOptions) -> Boolean): Preparation<T> = Preparation(
        context = context,
        definition = definition,
        options = options,
        resolver = resolver,
        planner = planner,
        isUsed = isUsed,
    )

    private suspend fun written(ready: Prepared.Ready<T>): Prepared<T> {
        val commit = commit(ready.pending, ready.cause)
        if (commit !is Commit.Written) return ready
        return when (val next = preparation.prepare()) {
            is Prepared.Ready -> Prepared.Ready(next.state, emptyList(), next.cause)
            is Prepared.Refused -> next
        }
    }

    private suspend fun repaired(corrupt: Loading.Corrupt): Boolean = when (options.onCorrupt) {
        OnCorrupt.Fail -> false
        OnCorrupt.Reset -> replaced(corrupt, templateOf(corrupt), ConfigChangeCause.Reset)
        OnCorrupt.Restore -> replaced(corrupt, lastGoodOf(corrupt), ConfigChangeCause.Restored)
        OnCorrupt.Quarantine -> quarantined(corrupt)
    }

    private fun templateOf(corrupt: Loading.Corrupt): String? {
        val scope = scopeOf(corrupt.resource)
        val section = ConfigTemplates.rendering(definition, defaults).text
        if (scope == null || section == null) return null
        return preparation.sections.replace(outer = corrupt.text, at = scope.at, section = section)
    }

    private suspend fun lastGoodOf(corrupt: Loading.Corrupt): String? {
        val scope = scopeOf(corrupt.resource) ?: return null
        val records = history.records().asReversed()
        val blobs = records.mapNotNull { record ->
            val entry = record.resources.firstOrNull { found -> found.resource == corrupt.resource.name }
            entry?.blob
        }
        val section = blobs.firstNotNullOfOrNull { blob ->
            val text = history.text(blob).valueOrNull
            text?.let { found -> readableSection(found, corrupt.resource, scope) }
        }
        return section?.let { found ->
            preparation.sections.replace(
                outer = corrupt.text,
                at = scope.at,
                section = found,
            )
        }
    }

    private fun readableSection(text: String, resource: Resource, scope: ScopeOptions): String? {
        val section = preparation.sections.extract(text, scope.at) as? SectionRead.Found ?: return null
        val origin = LoadedUnit.originOf(resource, scope, profile = null)
        val isParsed = ConfigDocuments.parse(definition, origin, section.text) is DocumentParsing.Parsed
        return section.text.takeIf { isParsed }
    }

    private suspend fun replaced(corrupt: Loading.Corrupt, text: String?, cause: ConfigChangeCause): Boolean {
        val replacement = text?.takeUnless { found -> found == corrupt.text } ?: return false
        val change = Change(
            resource = corrupt.resource,
            before = corrupt.stamp,
            beforeText = corrupt.text,
            after = replacement,
        )
        return commit(listOf(change), cause) is Commit.Written
    }

    private suspend fun quarantined(corrupt: Loading.Corrupt): Boolean {
        val quarantine = Quarantine(
            resource = corrupt.resource,
            text = corrupt.text,
            stamp = corrupt.stamp,
            kind = Quarantines.CORRUPT,
        )
        val locked = context.storage.locked(listOf(corrupt.resource), context.lockTimeout) {
            Quarantines.moved(context.storage, quarantine, context.now())
        }
        val moved = locked.valueOr { null } ?: return false
        context.telemetry.quarantined()
        val event = ConfigEvent.Quarantined(
            definition = definition.id,
            resource = corrupt.resource.name,
            quarantine = moved.name,
        )
        context.telemetry.emit(event)
        return true
    }

    private fun scopeOf(resource: Resource): ScopeOptions? =
        options.scopes.firstOrNull { scope -> scope.resource == resource.name }

    private fun outcomeOf(commit: Commit): String = when (commit) {
        is Commit.Written -> OK
        is Commit.Conflicted -> CONFLICT
        is Commit.Failed -> commit.failure.name
    }

    private companion object {
        const val OK: String = "ok"
        const val CONFLICT: String = "conflict"
    }
}
