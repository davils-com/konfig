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
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.ConfigEvent
import com.davils.konfig.store.ConfigInspection
import com.davils.konfig.store.ConfigResult
import com.davils.konfig.store.ConfigUpdate
import com.davils.konfig.store.InspectedResource
import com.davils.konfig.store.history.ConfigSnapshot
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceChange
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.kore.core.concurrency.OnceFlag
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class Session<T>(engine: Engine<T>, initial: State<T>, private val onClosed: (Session<T>) -> Unit) {
    private val live: Live<T> = Live(engine, initial)
    private val writes: Writes<T> = Writes(live)
    private val revisions: Revisions<T> = Revisions(live, writes)
    private val context: StoreContext = engine.context
    private val history: History = engine.history
    private val mutex: Mutex = Mutex()
    private val closing: OnceFlag = OnceFlag()
    private val scheduler: WriteScheduler? = engine.options.coalescing?.let(::WriteScheduler)
    private var jobs: List<Job> = emptyList()

    val definition: ConfigDefinition<T> = engine.definition

    val value: StateFlow<T> = live.value.asStateFlow()

    val pendingRestart: StateFlow<List<JsonPointer>> = live.pendingRestart.asStateFlow()

    val warnings: StateFlow<List<ConfigDiagnostic>> = live.warnings.asStateFlow()

    val changes: Flow<ConfigUpdate> get() = live.fanout.subscribe()

    val isClosed: Boolean get() = closing.isSet

    val isDegraded: Boolean get() = live.isFailing

    val current: State<T> get() = live.state

    val isWritable: Boolean get() = live.refusalOf(scope = null) == null

    fun degrade(loading: Loading.Refusal) {
        live.degraded(isNowFailing = true)
        val event = ConfigEvent.ReloadFailed(
            definition = definition.id,
            outcome = Outcomes.nameOf(loading),
            reasons = Outcomes.reasonsOf(loading),
        )
        context.telemetry.emit(event)
    }

    fun start() {
        context.telemetry.changeOpen(1)
        val scope = context.configuration.scope
        val watching = scope
            .takeIf { context.configuration.isWatching }
            ?.launch(start = CoroutineStart.UNDISPATCHED) { watched() }
        val writing = scheduler?.let { found -> scope.launch { found.run { flushedLater() } } }
        jobs = listOfNotNull(watching, writing)
    }

    suspend fun update(scope: ConfigScope?, transform: (T) -> T): ConfigResult {
        if (scheduler != null && scope == null) return coalesced(scheduler, transform)
        return guarded {
            writes.flushed()
            writes.retried { writes.updated(scope, transform) }
        }
    }

    suspend fun reset(pointer: JsonPointer, scope: ConfigScope?): ConfigResult = guarded {
        val origins = live.state.resolution.origins
        live.refusalOf(scope) ?: writes.applied(
            live.engine.planner.reset(origins, live.targetOf(scope), pointer),
            ConfigChangeCause.Reset,
        )
    }

    suspend fun reload(): ConfigResult = guarded { writes.reloaded(ConfigChangeCause.Reloaded) }

    suspend fun flush(): ConfigResult = guarded {
        val result = writes.flushed()
        live.takeDropped() ?: result ?: ConfigResult.Unchanged
    }

    suspend fun backup(label: String): ConfigResult =
        revisions.labelRefusal(label) ?: guarded { revisions.backedUp(label) }

    suspend fun history(): List<ConfigSnapshot> {
        val names = live.state.units
            .map { unit -> unit.resource.name }
            .toSet()
        return history.snapshots().filter { snapshot -> snapshot.resources.any { name -> name in names } }
    }

    suspend fun restore(snapshot: ConfigSnapshot): ConfigResult = guarded {
        live.refusalOf(scope = null) ?: revisions.restored(snapshot)
    }

    suspend fun rollback(): ConfigResult {
        val latest = history().firstOrNull { snapshot ->
            val cause = snapshot.cause
            cause != null && cause != ConfigChangeCause.Restored
        } ?: return ConfigResult.Unchanged
        return restore(latest)
    }

    suspend fun downgrade(to: Int): ConfigResult = revisions.downgradeRefusal(to) ?: guarded {
        val result = live.refusalOf(scope = null) ?: revisions.downgraded(to)
        if (live.isRetired) jobs.forEach(Job::cancel)
        result
    }

    suspend fun erase(): ConfigResult = guarded { live.refusalOf(scope = null) ?: revisions.erased() }

    suspend fun create(): ConfigResult = guarded { live.refusalOf(scope = null) ?: revisions.created() }

    suspend fun close() {
        if (!closing.trySet()) return
        if (scheduler != null) mutex.withLock { writes.flushed() }
        scheduler?.close()
        jobs.forEach(Job::cancel)
        live.fanout.close()
        if (live.isFailing) context.telemetry.changeDegraded(-1)
        context.telemetry.changeOpen(-1)
        context.telemetry.emit(ConfigEvent.Closed(definition.id))
        onClosed(this)
    }

    fun inspection(masked: (T) -> String): ConfigInspection {
        val shown = live.state
        val resources = shown.units.map { unit ->
            InspectedResource(
                name = unit.resource.name,
                scope = unit.scope.scope,
                profile = unit.profile,
                role = unit.role,
                at = unit.scope.at,
                version = unit.storedVersion,
                isPresent = unit.document != null,
                isWritable = unit.isWritable,
                isNewer = unit.isNewer,
            )
        }
        return ConfigInspection(
            id = definition.id,
            version = definition.version,
            resources = resources,
            warnings = shown.warnings,
            pendingRestart = live.pendingRestart.value,
            isWritable = isWritable,
            isDegraded = live.isFailing,
            text = masked(live.value.value),
        )
    }

    private suspend fun flushedLater() {
        guarded { writes.flushed() ?: ConfigResult.Unchanged }
    }

    private suspend fun guarded(block: suspend () -> ConfigResult): ConfigResult {
        if (isClosed) return ConfigResult.Closed
        return mutex.withLock { block() }
    }

    private suspend fun coalesced(scheduler: WriteScheduler, transform: (T) -> T): ConfigResult {
        val result = guarded { live.refusalOf(scope = null) ?: writes.provisional(transform) }
        if (result is ConfigResult.Applied) scheduler.signal()
        return result
    }

    @OptIn(FlowPreview::class)
    private suspend fun watched() {
        val watched = context.storage.watch().onStart { emit(ResourceChange.Resynchronized) }
        val changes = watched.filter { change ->
            change !is ResourceChange.Changed || change.resource in live.state.watched
        }
        changes.debounce(context.configuration.watchDebounce).collect { followed() }
    }

    private suspend fun followed() {
        mutex.withLock {
            val state = live.state
            val stamps = state.watched.map { resource ->
                context.storage.stampOf(resource, context.configuration.maxResourceSize).valueOrNull
            }
            val isCurrent = state.watched.zip(stamps).all { [resource, stamp] -> stamp == expectedOf(state, resource) }
            if (!isCurrent) writes.reloaded(ConfigChangeCause.Reloaded)
        }
    }

    private fun expectedOf(state: State<T>, resource: Resource): ResourceStamp =
        state.units.firstOrNull { unit -> unit.resource == resource }?.stamp ?: ResourceStamp.ABSENT
}
