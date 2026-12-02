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

import com.davils.kollect.core.health.HealthStatus
import com.davils.konfetti.testing.testEventBus
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.fixture.FaultyStorage
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.Server
import com.davils.konfig.store.fixture.awaited
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.onlyWhen
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.recorderOf
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.store.storage.memoryStorage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val SERVER_YAML: String = "server.yaml"
private const val QUIET: Long = 100L
private const val HOST: String = "explicit.example"

private val FAILED: ResourceWrite = ResourceWrite.Failed(StorageFailure.Failed)

class CoalescingTest : FunSpec({
    coroutineTestScope = true

    context("coalesced writes") {
        test("change the value at once and write after a quiet moment") {
            val storage = memoryStorage()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER) {
                    coalescing {
                        debounce = QUIET.milliseconds
                        maxDelay = 1.seconds
                    }
                }
                config.update { server -> server.copy(port = 1) }.shouldBeInstanceOf<ConfigResult.Applied>()
                config.update { server -> server.copy(port = 2) }.shouldBeInstanceOf<ConfigResult.Applied>()
                config.value.value.port shouldBe 2
                storage.textOf(config(SERVER_YAML)) shouldBe null
                delay(QUIET.milliseconds * 2)
                storage.textOf(config(SERVER_YAML)).orEmpty() shouldContain "port: 2"
                config.history().size shouldBe 1
            }
        }

        test("are written by a flush, by an update of an explicit scope and by closing") {
            val storage = memoryStorage()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER) { coalescing { debounce = 1.seconds } }
                config.flush() shouldBe ConfigResult.Unchanged
                config.update { server -> server.copy(port = 1) }
                config.flush().shouldBeInstanceOf<ConfigResult.Applied>()
                storage.textOf(config(SERVER_YAML)).orEmpty() shouldContain "port: 1"
                config.update { server -> server.copy(port = 2) }
                config.update(ConfigScope.User) { server -> server.copy(host = HOST) }
                storage.textOf(config(SERVER_YAML)).orEmpty() shouldContain "port: 2"
                config.update { server -> server.copy(port = 3) }
                config.close()
                storage.textOf(config(SERVER_YAML)).orEmpty() shouldContain "port: 3"
            }
        }

        test("are discarded when their write fails, so the value returns to what is stored") {
            val storage = memoryStorage()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER) { coalescing { debounce = 1.seconds } }
                config.update { server -> server.copy(port = 1) }
                storage.put(config(SERVER_YAML), "port: [broken\n")
                (config.flush() is ConfigResult.Applied) shouldBe false
                config.value.value shouldBe Server()
            }
        }

        test("report a write that failed in the background through flush, an event and the health") {
            val scope = CoroutineScope(currentCoroutineContext() + Job())
            val bus = testEventBus(scope)
            val recorder = recorderOf(bus)
            val storage = FaultyStorage(memoryStorage())
            withStore(storage, block = {
                isWatching = false
                events = bus
            }) { store ->
                val config = store.opened(SERVER) {
                    coalescing {
                        debounce = QUIET.milliseconds
                        maxDelay = 1.seconds
                    }
                }
                storage.writes = { resource -> onlyWhen(isAffected = resource == config(SERVER_YAML), result = FAILED) }
                config.update { server -> server.copy(port = 1) }.shouldBeInstanceOf<ConfigResult.Applied>()
                delay(QUIET.milliseconds * 2)
                config.value.value shouldBe Server()
                config.isDegraded shouldBe true
                config.inspect().isDegraded shouldBe true
                store.check().status shouldBe HealthStatus.Degraded
                recorder.awaited { event -> event is ConfigEvent.PendingDropped }.toString() shouldBe
                    "PendingDropped(server, Failed)"
                config.flush() shouldBe ConfigResult.Failed(SERVER_YAML, StorageFailure.Failed)
                config.flush() shouldBe ConfigResult.Unchanged
                config.isDegraded shouldBe true
                storage.writes = { null }
                config.update { server -> server.copy(port = 2) }
                config.flush().shouldBeInstanceOf<ConfigResult.Applied>()
                config.isDegraded shouldBe false
                store.check().status shouldBe HealthStatus.Up
            }
            scope.cancel()
        }

        test("keep the failure of a write that an update of a scope caused until the next flush") {
            val storage = FaultyStorage(memoryStorage())
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER) { coalescing { debounce = 1.seconds } }
                val failed = mutableListOf<Resource>()
                storage.writes = { resource ->
                    val isAffected = resource == config(SERVER_YAML) && failed.isEmpty()
                    if (isAffected) failed += resource
                    onlyWhen(isAffected = isAffected, result = FAILED)
                }
                config.update { server -> server.copy(port = 1) }
                config
                    .update(ConfigScope.User) { server -> server.copy(host = HOST) }
                    .shouldBeInstanceOf<ConfigResult.Applied>()
                config.isDegraded shouldBe false
                config.value.value shouldBe Server(host = HOST)
                config.flush() shouldBe ConfigResult.Failed(SERVER_YAML, StorageFailure.Failed)
            }
        }

        test("report the changes a failed write drops on closing") {
            val scope = CoroutineScope(currentCoroutineContext() + Job())
            val bus = testEventBus(scope)
            val recorder = recorderOf(bus)
            val storage = FaultyStorage(memoryStorage())
            withStore(storage, block = {
                isWatching = false
                events = bus
            }) { store ->
                val config = store.opened(SERVER) { coalescing { debounce = 1.seconds } }
                config.update { server -> server.copy(port = 1) }
                storage.writes = { resource -> onlyWhen(isAffected = resource == config(SERVER_YAML), result = FAILED) }
                config.close()
                store.check().status shouldBe HealthStatus.Up
            }
            recorder.awaited { event -> event is ConfigEvent.PendingDropped }.definition shouldBe "server"
            scope.cancel()
        }

        test("refuse an invalid value at once") {
            withStore(memoryStorage(), block = { isWatching = false }) { store ->
                val config = store.opened(SERVER) {
                    scope(ConfigScope.User, SERVER_YAML) { isReadOnly = true }
                    coalescing()
                }
                config.update { server -> server.copy(port = 1) }.shouldBeInstanceOf<ConfigResult.ReadOnly>()
            }
        }
    }
})
