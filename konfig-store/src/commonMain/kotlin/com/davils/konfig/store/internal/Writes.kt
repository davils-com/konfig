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

import com.davils.konfig.core.change.ConfigChangeCause
import com.davils.konfig.core.change.ConfigChanges
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.core.plan.ConfigPlan
import com.davils.konfig.core.resolve.Resolution
import com.davils.konfig.store.ConfigEvent
import com.davils.konfig.store.ConfigResult

private const val OK: String = "ok"

internal class Writes<T>(private val live: Live<T>) {
    private val engine = live.engine
    private val context = live.context
    private val definition = live.definition

    suspend fun retried(block: suspend () -> ConfigResult): ConfigResult {
        val first = block()
        if (first !is ConfigResult.Conflict) return first
        reloaded(ConfigChangeCause.Reloaded)
        return block()
    }

    suspend fun updated(scope: ConfigScope?, transform: (T) -> T): ConfigResult {
        val refusal = live.refusalOf(scope)
        if (refusal != null) return refusal
        val next = transform(live.state.value)
        val plan = engine.planner.update(live.state.resolution, live.targetOf(scope), next)
        return applied(plan, ConfigChangeCause.Updated)
    }

    suspend fun provisional(transform: (T) -> T): ConfigResult {
        val state = live.state
        val shown = live.pending ?: state.value
        val next = transform(shown)
        val plan = engine.planner.update(state.resolution, live.targetOf(scope = null), next)
        val problem = problemOf(plan, engine.preparation.resolve(unitsOf(plan), state.extra))
        if (problem != null) return observed(problem)
        live.pending = next
        val changes = ConfigChanges.between(
            definition = definition,
            before = shown,
            after = next,
            origins = state.resolution.origins,
            cause = ConfigChangeCause.Updated,
        )
        live.shown(next, changes)
        return ConfigResult.Applied(changes, plan.shadowed, plan.diagnostics)
    }

    suspend fun flushed(): ConfigResult? {
        val next = live.pending ?: return null
        live.pending = null
        val result = retried { updated(scope = null) { next } }
        val isKept = result is ConfigResult.Applied || result == ConfigResult.Unchanged
        if (!isKept) dropped(result)
        return result
    }

    private fun dropped(result: ConfigResult) {
        live.shown(live.state.value, changes = emptyList())
        live.dropped = result
        live.writeDegraded(isNowFailing = true)
        context.telemetry.emit(
            ConfigEvent.PendingDropped(definition = definition.id, outcome = Outcomes.nameOf(result)),
        )
    }

    suspend fun applied(plan: ConfigPlan, cause: ConfigChangeCause): ConfigResult {
        val resolution = engine.preparation.resolve(unitsOf(plan), live.state.extra)
        val problem = problemOf(plan, resolution)
        if (problem != null) return observed(problem)
        val plaintext = (resolution as Resolution.Resolved<T>).plaintext
        val changes = plan.writes.map { write ->
            val unit = live.state.units[write.index]
            Change(
                resource = unit.resource,
                before = unit.stamp,
                beforeText = unit.outer,
                after = engine.preparation.textOf(unit, write.text),
                isPrivate = unit.origin in plaintext,
                migratedFrom = unit.migratedFrom,
            )
        }
        return written(changes, cause) { result ->
            ConfigResult.Applied(result.changes, plan.shadowed, plan.diagnostics + result.diagnostics)
        }
    }

    fun observed(result: ConfigResult): ConfigResult {
        val rejected = result as? ConfigResult.Rejected ?: return result
        val event = ConfigEvent.WriteFailed(
            definition = definition.id,
            outcome = Outcomes.nameOf(rejected),
            reasons = FailureReasons(diagnostics = rejected.diagnostics),
        )
        context.telemetry.emit(event)
        return rejected
    }

    suspend fun written(
        changes: List<Change>,
        cause: ConfigChangeCause,
        onApplied: (ConfigResult.Applied) -> ConfigResult,
    ): ConfigResult {
        val effective = changes.filter { change ->
            change.after?.let { text -> context.storage.canonicalOf(change.resource, text) } != change.beforeText
        }
        if (effective.isEmpty()) return ConfigResult.Unchanged
        return resultOf(engine.commit(effective, cause)) {
            val reload = reloaded(cause) as? ConfigResult.Applied
            onApplied(reload ?: ConfigResult.Applied(emptyList(), emptyList(), emptyList()))
        }
    }

    suspend fun resultOf(commit: Commit, onWritten: suspend (Commit.Written) -> ConfigResult): ConfigResult =
        when (commit) {
            is Commit.Written -> {
                live.writeDegraded(isNowFailing = false)
                onWritten(commit)
            }

            is Commit.Conflicted -> {
                ConfigResult.Conflict(commit.resource.name)
            }

            is Commit.Failed -> {
                Outcomes.failedOf(commit.resource, commit.failure, context)
            }
        }

    suspend fun reloaded(cause: ConfigChangeCause): ConfigResult = when (val prepared = engine.settled()) {
        is Prepared.Ready -> ready(prepared.state, cause)
        is Prepared.Refused -> failed(prepared.loading)
    }

    private fun problemOf(plan: ConfigPlan, resolution: Resolution<T>): ConfigResult? =
        ConfigResult.Rejected(plan.diagnostics).takeIf { plan.isRejected }
            ?: ConfigResult.Unchanged.takeIf { plan.isEmpty }
            ?: ConfigResult.Rejected(resolution.diagnostics).takeIf { resolution is Resolution.Rejected }

    private fun unitsOf(plan: ConfigPlan): List<LoadedUnit> {
        val contents = plan.writes.associate { write -> write.index to write.content }
        return live.state.units.mapIndexed { index, unit -> unit.copy(content = contents[index] ?: unit.content) }
    }

    private fun ready(next: State<T>, cause: ConfigChangeCause): ConfigResult {
        live.degraded(isNowFailing = false)
        val previous = live.state
        live.state = next
        val changes = ConfigChanges.between(
            definition = definition,
            before = previous.value,
            after = next.value,
            origins = next.resolution.origins,
            cause = cause,
        )
        live.shown(live.pending ?: next.value, changes)
        context.telemetry.reloaded(OK)
        if (cause == ConfigChangeCause.Reloaded && changes.isNotEmpty()) {
            context.telemetry.emit(ConfigEvent.Reloaded(definition = definition.id, changes = changes.size))
        }
        val applied = ConfigResult.Applied(changes, emptyList(), next.warnings)
        return applied.takeIf { changes.isNotEmpty() } ?: ConfigResult.Unchanged
    }

    private fun failed(loading: Loading.Refusal): ConfigResult {
        live.degraded(isNowFailing = true)
        val result = Outcomes.resultOf(loading)
        val name = Outcomes.nameOf(loading)
        context.telemetry.reloaded(name)
        val event = ConfigEvent.ReloadFailed(
            definition = definition.id,
            outcome = name,
            reasons = Outcomes.reasonsOf(loading),
        )
        context.telemetry.emit(event)
        return result
    }
}
