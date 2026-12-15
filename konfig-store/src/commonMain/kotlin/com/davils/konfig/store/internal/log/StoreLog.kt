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

package com.davils.konfig.store.internal.log

import com.davils.konfig.store.ConfigEvent
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.record.LogEventBuilder

private const val OPENED: String = "A configuration was opened"
private const val OPEN_FAILED: String = "A configuration could not be opened"
private const val WRITTEN: String = "Resources of a configuration were written"
private const val WRITE_FAILED: String = "A write of a configuration failed and wrote nothing"
private const val RELOADED: String = "A configuration was reloaded with changed values"
private const val RELOAD_FAILED: String = "A reload of a configuration failed and it keeps its last good value"
private const val QUARANTINED: String = "A corrupt resource of a configuration was set aside"
private const val RECOVERED: String = "The journal of an interrupted write of a configuration was settled"
private const val MANIFEST_QUARANTINED: String = "A damaged manifest of the history of a configuration was set aside"
private const val SNAPSHOT_REFUSED: String = "A snapshot of a configuration was not kept because its manifest is full"
private const val PENDING_DROPPED: String = "Coalesced changes were dropped because their write failed"
private const val RESTORED: String = "A snapshot of a configuration was restored"
private const val CLOSED: String = "A configuration was closed"

internal class StoreLog(private val writer: LogWriter, private val storage: String) {
    fun observed(event: ConfigEvent) {
        writer.write(levelOf(event)) {
            field(name = DEFINITION_KEY, value = event.definition)
            field(name = STORAGE_KEY, value = storage)
            details(event)
            messageOf(event)
        }
    }

    private companion object {
        fun levelOf(event: ConfigEvent): LogLevel = when (event) {
            is ConfigEvent.Opened -> LogLevel.Info
            is ConfigEvent.OpenFailed -> LogLevel.Warn
            is ConfigEvent.Written -> LogLevel.Info
            is ConfigEvent.WriteFailed -> LogLevel.Warn
            is ConfigEvent.Reloaded -> LogLevel.Info
            is ConfigEvent.ReloadFailed -> LogLevel.Warn
            is ConfigEvent.Quarantined -> LogLevel.Error
            is ConfigEvent.Recovered -> LogLevel.Warn
            is ConfigEvent.ManifestQuarantined -> LogLevel.Error
            is ConfigEvent.SnapshotRefused -> LogLevel.Warn
            is ConfigEvent.PendingDropped -> LogLevel.Warn
            is ConfigEvent.Restored -> LogLevel.Info
            is ConfigEvent.Closed -> LogLevel.Debug
        }

        fun messageOf(event: ConfigEvent): String = when (event) {
            is ConfigEvent.Opened -> OPENED
            is ConfigEvent.OpenFailed -> OPEN_FAILED
            is ConfigEvent.Written -> WRITTEN
            is ConfigEvent.WriteFailed -> WRITE_FAILED
            is ConfigEvent.Reloaded -> RELOADED
            is ConfigEvent.ReloadFailed -> RELOAD_FAILED
            is ConfigEvent.Quarantined -> QUARANTINED
            is ConfigEvent.Recovered -> RECOVERED
            is ConfigEvent.ManifestQuarantined -> MANIFEST_QUARANTINED
            is ConfigEvent.SnapshotRefused -> SNAPSHOT_REFUSED
            is ConfigEvent.PendingDropped -> PENDING_DROPPED
            is ConfigEvent.Restored -> RESTORED
            is ConfigEvent.Closed -> CLOSED
        }

        fun LogEventBuilder.details(event: ConfigEvent) {
            when (event) {
                is ConfigEvent.Opened -> field(name = RESOURCES_KEY, value = event.resources)
                is ConfigEvent.OpenFailed -> field(name = OUTCOME_KEY, value = event.outcome)
                is ConfigEvent.Written -> written(event)
                is ConfigEvent.WriteFailed -> field(name = OUTCOME_KEY, value = event.outcome)
                is ConfigEvent.Reloaded -> field(name = CHANGES_KEY, value = event.changes)
                is ConfigEvent.ReloadFailed -> field(name = OUTCOME_KEY, value = event.outcome)
                is ConfigEvent.Quarantined -> quarantined(event)
                is ConfigEvent.Recovered -> field(name = OUTCOME_KEY, value = event.outcome)
                is ConfigEvent.SnapshotRefused -> field(name = CODE_KEY, value = event.code)
                is ConfigEvent.PendingDropped -> field(name = OUTCOME_KEY, value = event.outcome)
                is ConfigEvent.Restored -> field(name = SNAPSHOT_KEY, value = event.snapshot)
                is ConfigEvent.ManifestQuarantined, is ConfigEvent.Closed -> Unit
            }
        }

        fun LogEventBuilder.written(event: ConfigEvent.Written) {
            field(name = CAUSE_KEY, value = event.cause.name)
            field(name = RESOURCES_KEY, value = event.resources)
        }

        fun LogEventBuilder.quarantined(event: ConfigEvent.Quarantined) {
            field(name = RESOURCE_KEY, value = event.resource)
            field(name = QUARANTINE_KEY, value = event.quarantine)
        }
    }
}
