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
import com.davils.konfig.core.change.ConfigChange
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.core.restart.RestartHolding
import com.davils.konfig.core.restart.restartHolding
import com.davils.konfig.store.ConfigResult
import com.davils.konfig.store.ConfigUpdate
import kotlinx.coroutines.flow.MutableStateFlow

private const val NO_SCOPE: String = "no scope of the configuration can be written"
private const val READ_ONLY_STORAGE: String = "the storage is read-only"
private const val NEWER: String = "a resource was written by a newer version of the definition"
private const val RETIRED: String = "the configuration was downgraded and must be opened again"

internal class Live<T>(val engine: Engine<T>, initial: State<T>) {
    private val holding: RestartHolding<T> = engine.definition.restartHolding(initial.value)

    val context: StoreContext = engine.context

    val definition: ConfigDefinition<T> = engine.definition

    val fanout: Fanout = Fanout(context.configuration.changeBuffer)

    val value: MutableStateFlow<T> = MutableStateFlow(initial.value)

    val pendingRestart: MutableStateFlow<List<JsonPointer>> = MutableStateFlow(emptyList())

    val warnings: MutableStateFlow<List<ConfigDiagnostic>> = MutableStateFlow(initial.warnings)

    var state: State<T> = initial

    var pending: T? = null

    var isRetired: Boolean = false

    var dropped: ConfigResult? = null

    private var isReadFailing: Boolean = false

    private var isWriteFailing: Boolean = false

    val isFailing: Boolean get() = isReadFailing || isWriteFailing

    fun shown(next: T, changes: List<ConfigChange>) {
        val held = holding.hold(next)
        value.value = held.value
        pendingRestart.value = held.pending
        warnings.value = state.warnings
        if (changes.isNotEmpty()) fanout.publish(ConfigUpdate.Changed(changes))
    }

    fun degraded(isNowFailing: Boolean) {
        val isFailingBefore = isFailing
        isReadFailing = isNowFailing
        reported(isFailingBefore)
    }

    fun writeDegraded(isNowFailing: Boolean) {
        val isFailingBefore = isFailing
        isWriteFailing = isNowFailing
        reported(isFailingBefore)
    }

    fun takeDropped(): ConfigResult? {
        val found = dropped
        dropped = null
        return found
    }

    private fun reported(isFailingBefore: Boolean) {
        if (isFailingBefore == isFailing) return
        context.telemetry.changeDegraded(1.takeIf { isFailing } ?: -1)
    }

    fun refusalOf(scope: ConfigScope?): ConfigResult.ReadOnly? {
        val reason = RETIRED.takeIf { isRetired }
            ?: READ_ONLY_STORAGE.takeIf { context.storage.isReadOnly }
            ?: NEWER.takeIf { state.isNewer }
            ?: NO_SCOPE.takeIf { writableScopeOf(scope) == null }
        return reason?.let(ConfigResult::ReadOnly)
    }

    fun targetOf(scope: ConfigScope?): ConfigScope {
        val requested = scope ?: engine.options.writeTo
        return engine.options.scopes
            .first { declared -> declared.scope == requested }
            .scope
    }

    private fun writableScopeOf(scope: ConfigScope?): ConfigScope? {
        val options = engine.options
        val requested = scope ?: options.writeTo
        val found = options.scopes.firstOrNull { declared -> declared.scope == requested && !declared.isReadOnly }
        return found?.scope
    }
}
