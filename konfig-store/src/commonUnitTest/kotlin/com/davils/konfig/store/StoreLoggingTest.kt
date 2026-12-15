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
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.fixture.RecordingLogger
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.valueOf
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.memoryStorage
import com.davils.kore.kheck.record.LogValue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import kotlin.coroutines.cancellation.CancellationException

private const val BROKEN: String = "port: [broken\n"
private const val SERVER_YAML: String = "server.yaml"
private const val DEFINITION_KEY: String = "konfig.definition"
private const val STORAGE_KEY: String = "konfig.storage"
private const val LOGGING_FAILURES: String = "konfig.logging_failures"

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
