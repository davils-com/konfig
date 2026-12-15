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
import com.davils.konfig.store.StoreViolationCodes
import com.davils.konfig.store.fixture.CORRUPT_OUTCOME
import com.davils.konfig.store.fixture.ChildlessLogger
import com.davils.konfig.store.fixture.EVENT_DEFINITION
import com.davils.konfig.store.fixture.EVERY_EVENT
import com.davils.konfig.store.fixture.LoggedRecord
import com.davils.konfig.store.fixture.QUARANTINED_RESOURCE
import com.davils.konfig.store.fixture.QUARANTINE_NAME
import com.davils.konfig.store.fixture.RELOADED_CHANGES
import com.davils.konfig.store.fixture.ROOT_LOGGER
import com.davils.konfig.store.fixture.RecordingLogger
import com.davils.konfig.store.fixture.SNAPSHOT_ID
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.record.LogValue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.coroutines.cancellation.CancellationException

private const val STORAGE: String = "memory"

private fun text(value: String): LogValue = LogValue.Text(value)

private fun number(value: Long): LogValue = LogValue.Integer(value)

private val COMMON: Map<String, LogValue> =
    mapOf(DEFINITION_KEY to LogValue.Text(EVENT_DEFINITION), STORAGE_KEY to LogValue.Text(STORAGE))

private inline fun <reified T : ConfigEvent> recordOf(): LoggedRecord {
    val logger = RecordingLogger()
    val log = StoreLog(writer = LogWriter(logger) { _ -> }, storage = STORAGE)
    log.observed(EVERY_EVENT.filterIsInstance<T>().single())
    return logger.records.single()
}

private fun LoggedRecord.shouldShow(level: LogLevel, message: String, details: Map<String, LogValue> = emptyMap()) {
    this.level shouldBe level
    this.message shouldBe message
    fields shouldBe COMMON + details
}

class StoreLogTest : FunSpec({
    context("the record of an event") {
        test("of an opening is information with the count of its resources") {
            recordOf<ConfigEvent.Opened>().shouldShow(
                LogLevel.Info,
                "A configuration was opened",
                mapOf(RESOURCES_KEY to number(2L)),
            )
        }

        test("of a failed opening is a warning with its outcome") {
            recordOf<ConfigEvent.OpenFailed>().shouldShow(
                LogLevel.Warn,
                "A configuration could not be opened",
                mapOf(OUTCOME_KEY to text(CORRUPT_OUTCOME)),
            )
        }

        test("of a write is information with its cause by name and the count of its resources") {
            recordOf<ConfigEvent.Written>().shouldShow(
                LogLevel.Info,
                "Resources of a configuration were written",
                mapOf(CAUSE_KEY to text("Updated"), RESOURCES_KEY to number(1L)),
            )
        }

        test("of a failed write is a warning with its outcome") {
            recordOf<ConfigEvent.WriteFailed>().shouldShow(
                LogLevel.Warn,
                "A write of a configuration failed and wrote nothing",
                mapOf(OUTCOME_KEY to text("Conflict")),
            )
        }

        test("of a reload is information with the count of its changes") {
            recordOf<ConfigEvent.Reloaded>().shouldShow(
                LogLevel.Info,
                "A configuration was reloaded with changed values",
                mapOf(CHANGES_KEY to number(RELOADED_CHANGES.toLong())),
            )
        }

        test("of a failed reload is a warning with its outcome") {
            recordOf<ConfigEvent.ReloadFailed>().shouldShow(
                LogLevel.Warn,
                "A reload of a configuration failed and it keeps its last good value",
                mapOf(OUTCOME_KEY to text(CORRUPT_OUTCOME)),
            )
        }

        test("of a quarantine is an error with the resource and the name it was moved to") {
            recordOf<ConfigEvent.Quarantined>().shouldShow(
                LogLevel.Error,
                "A corrupt resource of a configuration was set aside",
                mapOf(RESOURCE_KEY to text(QUARANTINED_RESOURCE), QUARANTINE_KEY to text(QUARANTINE_NAME)),
            )
        }

        test("of a recovery is a warning with its outcome") {
            recordOf<ConfigEvent.Recovered>().shouldShow(
                LogLevel.Warn,
                "The journal of an interrupted write of a configuration was settled",
                mapOf(OUTCOME_KEY to text("RolledBack")),
            )
        }

        test("of a quarantined manifest is an error") {
            recordOf<ConfigEvent.ManifestQuarantined>().shouldShow(
                LogLevel.Error,
                "A damaged manifest of the history of a configuration was set aside",
            )
        }

        test("of a refused snapshot is a warning with the code of the refusal") {
            recordOf<ConfigEvent.SnapshotRefused>().shouldShow(
                LogLevel.Warn,
                "A snapshot of a configuration was not kept because its manifest is full",
                mapOf(CODE_KEY to text(StoreViolationCodes.MANIFEST_TOO_LARGE.value)),
            )
        }

        test("of dropped changes is a warning with the outcome of their write") {
            recordOf<ConfigEvent.PendingDropped>().shouldShow(
                LogLevel.Warn,
                "Coalesced changes were dropped because their write failed",
                mapOf(OUTCOME_KEY to text("Failed")),
            )
        }

        test("of a restore is information with the id of the snapshot") {
            recordOf<ConfigEvent.Restored>().shouldShow(
                LogLevel.Info,
                "A snapshot of a configuration was restored",
                mapOf(SNAPSHOT_KEY to text(SNAPSHOT_ID)),
            )
        }

        test("of a close is a debug record") {
            recordOf<ConfigEvent.Closed>().shouldShow(LogLevel.Debug, "A configuration was closed")
        }

        test("goes to the child logger store") {
            val logger = RecordingLogger()
            StoreLog(writer = LogWriter(logger) { _ -> }, storage = STORAGE).observed(EVERY_EVENT.last())

            logger.records.single().logger shouldBe "$ROOT_LOGGER.store"
        }

        test("is not written below the threshold of the logger") {
            val logger = RecordingLogger(threshold = LogLevel.Info)
            val log = StoreLog(writer = LogWriter(logger) { _ -> }, storage = STORAGE)

            log.observed(ConfigEvent.Closed(EVENT_DEFINITION))

            logger.records shouldBe emptyList()
        }
    }

    context("a logger that fails") {
        test("is contained and counted, a cancellation included") {
            listOf(IllegalStateException("broken"), CancellationException("cancelled")).forEach { failure ->
                val counted = mutableListOf<Long>()
                val logger = RecordingLogger { failure }
                val writer = LogWriter(logger) { count -> counted += count }
                val log = StoreLog(writer = writer, storage = STORAGE)

                EVERY_EVENT.forEach(log::observed)

                val total = EVERY_EVENT.size.toLong()
                writer.failureCount shouldBe total
                counted shouldBe (1L..total).toList()
            }
        }

        test("that cannot make its child leaves the store without a logger and counts it") {
            val counted = mutableListOf<Long>()
            val writer = LogWriter(ChildlessLogger(IllegalStateException("broken"))) { count -> counted += count }

            writer.logger shouldBe Logger.None
            writer.failureCount shouldBe 1L
            counted shouldBe listOf(1L)
        }
    }
})
