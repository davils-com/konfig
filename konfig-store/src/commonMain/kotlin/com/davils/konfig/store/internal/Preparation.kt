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

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.change.ConfigChangeCause
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.document.ConfigTexts
import com.davils.konfig.core.document.TextRendering
import com.davils.konfig.core.layer.ConfigLayer
import com.davils.konfig.core.layer.ConfigLayers
import com.davils.konfig.core.plan.ConfigPlanner
import com.davils.konfig.core.policy.OnInvalid
import com.davils.konfig.core.policy.OnUnknown
import com.davils.konfig.core.resolve.ConfigResolver
import com.davils.konfig.core.resolve.Resolution
import com.davils.konfig.store.OpeningOptions
import com.davils.konfig.store.ScopeOptions

internal class Preparation<T>(
    private val context: StoreContext,
    private val definition: ConfigDefinition<T>,
    private val options: OpeningOptions,
    private val resolver: ConfigResolver<T>,
    private val planner: ConfigPlanner<T>,
    isUsed: (ScopeOptions) -> Boolean = { _ -> true },
) {
    private val loader: UnitLoader<T> =
        UnitLoader(context = context, definition = definition, options = options, isUsed = isUsed)
    val sections: Sections = Sections(definition)

    suspend fun prepare(): Prepared<T> = when (val loading = loader.load()) {
        is Loading.Loaded -> resolved(loading)
        is Loading.Refusal -> Prepared.Refused(loading)
    }

    fun textOf(unit: LoadedUnit, sectionText: String?): String? = sections.replace(
        unit.outer,
        unit.scope.at,
        sectionText,
    )

    fun sectionOf(text: String, unit: LoadedUnit): SectionRead = sections.extract(text, unit.scope.at)

    suspend fun resolve(units: List<LoadedUnit>, extra: List<ConfigLayer>): Resolution<T> =
        resolver.resolve(units.map(LoadedUnit::layer) + extra)

    private suspend fun resolved(loading: Loading.Loaded): Prepared<T> {
        val reading = extraLayers()
        val extra = reading.flatMap { found -> found.layers }
        val [firstUnits, firstResolution] = cleanedOnce(loading.units, extra, resolve(loading.units, extra))
        val [units, final] = cleanedOnce(firstUnits, extra, firstResolution)
        val resolution = final as? Resolution.Resolved<T>
            ?: return Prepared.Refused(Loading.Invalid(final.diagnostics))
        val warnings = buildList {
            addAll(loading.diagnostics)
            reading.flatMapTo(this) { found -> found.diagnostics }
            addAll(resolution.diagnostics)
        }
        val state = State(
            units = units,
            watched = loading.watched,
            extra = extra,
            resolution = resolution,
            warnings = warnings,
        )
        return readied(state, loading)
    }

    private fun readied(state: State<T>, loading: Loading.Loaded): Prepared<T> {
        val renderings = state.units.map { unit -> unit to renderingOf(unit, isCleaned = unit !in loading.units) }
        val refusals = renderings.mapNotNull { [_, rendering] -> refusalOf(rendering) }
        if (refusals.isNotEmpty()) return Prepared.Refused(Loading.Invalid(refusals))
        val pending = renderings.mapNotNull { [unit, rendering] -> pendingOf(unit, rendering?.text) }
        val isMigrated = state.units.any(LoadedUnit::isMigrated)
        val cause = ConfigChangeCause.Migrated.takeIf { isMigrated } ?: ConfigChangeCause.Repaired
        return Prepared.Ready(state, pending, cause)
    }

    private suspend fun cleanedOnce(
        units: List<LoadedUnit>,
        extra: List<ConfigLayer>,
        resolution: Resolution<T>,
    ): Pair<List<LoadedUnit>, Resolution<T>> {
        val pointers = cleanupOf(resolution)
        if (pointers.isEmpty()) return units to resolution
        val cleaned = cleaned(units, resolution, pointers)
        return cleaned to resolve(cleaned, extra)
    }

    private fun extraLayers(): List<ExtraReading> {
        val prefix = options.environmentPrefix
        val environment = prefix?.let { found ->
            ConfigLayers.environment(definition, found, context.configuration.environment)
        }
        val overrides = ConfigLayers.overrides(definition, options.overrides)
        return listOfNotNull(
            environment,
            overrides,
        ).map { reading -> ExtraReading(reading.layers, reading.diagnostics) }
    }

    private fun cleanupOf(resolution: Resolution<T>): List<JsonPointer> {
        val policies = definition.policies
        val isRepairing = resolution is Resolution.Rejected && policies.onInvalid == OnInvalid.Repair
        val isDropping = resolution is Resolution.Resolved && policies.onUnknown == OnUnknown.Drop
        val errors = resolution.diagnostics.filter { diagnostic -> diagnostic.isError && isRepairing }
        val unknown = when (resolution) {
            is Resolution.Resolved -> resolution.unknown.filter { isDropping }
            is Resolution.Rejected -> emptyList()
        }
        return (errors.map(ConfigDiagnostic::pointer) + unknown).distinct()
    }

    private fun cleaned(
        units: List<LoadedUnit>,
        resolution: Resolution<T>,
        pointers: List<JsonPointer>,
    ): List<LoadedUnit> {
        val plan = planner.drop(resolution.origins, pointers)
        val contents = plan.writes.associate { write -> write.index to write.content }
        return units.mapIndexed { index, unit ->
            unit.copy(content = contents[index] ?: unit.content)
        }
    }

    private fun refusalOf(rendering: TextRendering?): ConfigDiagnostic? = when (rendering) {
        is TextRendering.Refused -> rendering.diagnostic
        is TextRendering.Rendered, null -> null
    }

    private fun renderingOf(unit: LoadedUnit, isCleaned: Boolean): TextRendering? {
        val isCandidate = unit.isWritable && !unit.isNewer && unit.document != null && (isCleaned || unit.isMigrated)
        return unit.takeIf { isCandidate }?.let { found ->
            ConfigTexts.rendering(definition = definition, document = found.document, content = found.content)
        }
    }

    private fun pendingOf(unit: LoadedUnit, section: String?): Change? {
        val text = section?.let { found -> textOf(unit, found) } ?: return null
        val change = Change(
            resource = unit.resource,
            before = unit.stamp,
            beforeText = unit.outer,
            after = text,
            migratedFrom = unit.migratedFrom,
        )
        return change.takeIf { context.storage.canonicalOf(unit.resource, text) != unit.outer }
    }

    private data class ExtraReading(val layers: List<ConfigLayer>, val diagnostics: List<ConfigDiagnostic>)
}
