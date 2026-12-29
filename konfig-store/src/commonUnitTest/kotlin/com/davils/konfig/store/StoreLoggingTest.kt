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

package com.davils.konfig.store

import com.davils.kollect.core.meterRegistry
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.configuration
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.fixture.FaultyStorage
import com.davils.konfig.store.fixture.LoggedRecord
import com.davils.konfig.store.fixture.RecordingLogger
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.SERVER_ONE_WAY
import com.davils.konfig.store.fixture.SERVER_V2
import com.davils.konfig.store.fixture.Server
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.valueOf
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.store.storage.memoryStorage
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.record.LogValue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.coroutines.cancellation.CancellationException

private const val BROKEN: String = "port: [broken\n"
private const val SERVER_YAML: String = "server.yaml"
private const val OLD_TEXT: String = "address: a.example"
private const val WRITTEN: String = "Resources of a configuration were written"
private const val SYSTEM_YAML: String = "system.yaml"
private const val WRITE_FAILED: String = "A write of a configuration failed and wrote nothing"
private const val REJECTED_HOST: String = "very-secret-host"
private const val MIGRATED_FROM: String = "konfig.migrated_from"
private const val VERSION: String = "konfig.version"
private const val DEFINITION_KEY: String = "konfig.definition"
private const val STORAGE_KEY: String = "konfig.storage"
private const val LOGGING_FAILURES: String = "konfig.logging_failures"

private fun RecordingLogger.of(message: String): List<LoggedRecord> =
    records.filter { record -> record.message == message }

private val RULED: ConfigDefinition<Server> = configuration("server") {
    validation { server -> if (server.host == REJECTED_HOST) fail("${server.host} is refused") }
}

class StoreLoggingTest : FunSpec({
    coroutineTestScope = true

    context("a store with a logger") {
        test("writes a record for every event, without an event bus, to its child logger store") {
            val logger = RecordingLogger()
            val storage = memoryStorage()
            withStore(storage, block = {
                this.logger = logger
                isWatching = false
            }) { store ->
                store.opened(SERVER).apply {
                    update { server -> server.copy(port = 2) }
                    storage.put(config(SERVER_YAML), linesOf("port: 3"))
                    reload()
                    rollback()
                    storage.put(config(SERVER_YAML), BROKEN)
                    reload()
                }
                storage.put(config("other.yaml"), BROKEN)
                store.open(SERVER) { scope(ConfigScope.User, "other.yaml") }
            }

            logger.messages shouldContainAll listOf(
                "A configuration was opened",
                "Resources of a configuration were written",
                "A configuration was reloaded with changed values",
                "A reload of a configuration failed and it keeps its last good value",
                "A snapshot of a configuration was restored",
                "A configuration was closed",
                "A configuration could not be opened",
            )
            logger.records.forEach { record ->
                record.logger shouldBe "app.store"
                record.fields[DEFINITION_KEY] shouldBe LogValue.Text("server")
                record.fields[STORAGE_KEY] shouldBe LogValue.Text("memory")
            }
        }

        test("tells what an update was rejected for and never the value") {
            val logger = RecordingLogger()
            withStore(memoryStorage(), block = {
                this.logger = logger
                isWatching = false
            }) { store ->
                val config = store.opened(RULED)
                config.update { server -> server.copy(host = REJECTED_HOST) }
                config.flush()
            }

            val record = logger.records.single { found -> found.message == WRITE_FAILED }
            record.level shouldBe LogLevel.Warn
            record.fields["konfig.outcome"] shouldBe LogValue.Text("Rejected")
            record.fields["konfig.finding_count"] shouldBe LogValue.Integer(1L)
            record.fields.getValue("konfig.findings").toString() shouldContain " at '"
            logger.records.forEach { found -> found.shown shouldNotContain REJECTED_HOST }
        }

        test("tells a migration once, from the old to the new version") {
            val logger = RecordingLogger()
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf(OLD_TEXT))
            withStore(storage, block = {
                this.logger = logger
                isWatching = false
            }) { store ->
                store.opened(SERVER_V2).downgrade(1)
            }

            val versions = logger.records.map { record -> record.fields[MIGRATED_FROM] to record.fields[VERSION] }
            versions shouldBe listOf(
                LogValue.Items(listOf(LogValue.Integer(1L))) to LogValue.Integer(2L),
                null to LogValue.Integer(2L),
                LogValue.Items(listOf(LogValue.Integer(2L))) to LogValue.Integer(1L),
                null to null,
            )
        }

        test("tells a migration that only a later update could write, from the version the text had") {
            val logger = RecordingLogger()
            val storage = FaultyStorage(memoryStorage())
            storage.put(config(SERVER_YAML), linesOf(OLD_TEXT))
            storage.writes = { ResourceWrite.Failed(StorageFailure.QuotaExceeded) }
            withStore(storage, block = {
                this.logger = logger
                isWatching = false
            }) { store ->
                val config = store.opened(SERVER_V2)
                storage.writes = { null }
                config.update { server -> server.copy(port = 2) }
                config.update { server -> server.copy(port = 3) }
            }

            logger.of(WRITTEN).map { record -> record.fields[MIGRATED_FROM] } shouldBe
                listOf(LogValue.Items(listOf(LogValue.Integer(1L))), null)
        }

        test("tells only the versions of the texts a migration wrote") {
            val logger = RecordingLogger()
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf(OLD_TEXT))
            storage.put(config(SYSTEM_YAML), linesOf("address: b.example"))
            withStore(storage, block = {
                this.logger = logger
                isWatching = false
            }) { store ->
                val config = store.opened(SERVER_V2) {
                    scope(ConfigScope.System, SYSTEM_YAML) { isReadOnly = true }
                    scope(ConfigScope.User, SERVER_YAML)
                }
                config.update { server -> server.copy(port = 2) }
            }

            logger.of(WRITTEN).map { record -> record.fields[MIGRATED_FROM] } shouldBe
                listOf(LogValue.Items(listOf(LogValue.Integer(1L))), null)
        }

        test("tells a downgrade that no migration leads to") {
            val logger = RecordingLogger()
            withStore(memoryStorage(), block = {
                this.logger = logger
                isWatching = false
            }) { store -> store.opened(SERVER_ONE_WAY).downgrade(1) }

            val record = logger.of(WRITE_FAILED).single()
            record.fields["konfig.outcome"] shouldBe LogValue.Text("Rejected")
            record.fields.getValue("konfig.findings").toString() shouldContain "irreversible"
        }

        test("tells the migration of a storage it cannot write when it opens") {
            val logger = RecordingLogger()
            val storage = FaultyStorage(memoryStorage())
            storage.put(config(SERVER_YAML), linesOf(OLD_TEXT))
            storage.isForcedReadOnly = true
            withStore(storage, block = {
                this.logger = logger
                isWatching = false
            }) { store -> store.opened(SERVER_V2) }

            val opened = logger.records.single { record -> record.message == "A configuration was opened" }
            opened.fields[MIGRATED_FROM] shouldBe LogValue.Items(listOf(LogValue.Integer(1L)))
            opened.fields[VERSION] shouldBe LogValue.Integer(2L)
        }

        test("writes a failure of its storage as an error, while it reads and while it writes") {
            val logger = RecordingLogger()
            val storage = FaultyStorage(memoryStorage())
            withStore(storage, block = {
                this.logger = logger
                isWatching = false
            }) { store ->
                val config = store.opened(SERVER)
                storage.writes = { ResourceWrite.Failed(StorageFailure.QuotaExceeded) }
                config.update { server -> server.copy(port = 2) }
                storage.reads = { ResourceRead.Failed(StorageFailure.AccessDenied) }
                config.reload()
            }

            val errors = logger.records.filter { record -> record.level == LogLevel.Error }
            errors.map { record -> record.fields["konfig.failure"] } shouldBe
                listOf(LogValue.Text("QuotaExceeded"), LogValue.Text("AccessDenied"))
        }

        test("keeps working when its logger fails, a cancellation included, and counts the failures") {
            val registry = meterRegistry()
            val logger = RecordingLogger { CancellationException("cancelled by the logger") }
            withStore(memoryStorage(), block = {
                this.logger = logger
                meters = registry
                isWatching = false
            }) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 2) }

                config.value.value.port shouldBe 2
                registry.valueOf(LOGGING_FAILURES, emptyList()) shouldBe 2.0
            }
        }
    }
})
