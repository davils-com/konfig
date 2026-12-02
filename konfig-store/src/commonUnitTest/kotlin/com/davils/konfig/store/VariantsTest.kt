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

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.katalog.core.fileSystem
import com.davils.katalog.core.memory.memory
import com.davils.katalog.core.memory.memoryProvider
import com.davils.katalog.core.path.Scheme
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.name.MetricName
import com.davils.kollect.core.snapshot.GaugePoint
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.konfetti.testing.testEventBus
import com.davils.konfig.core.configuration
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.fixture.FaultyStorage
import com.davils.konfig.store.fixture.MEMORY
import com.davils.konfig.store.fixture.ROOT
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.STATE
import com.davils.konfig.store.fixture.Server
import com.davils.konfig.store.fixture.WINDOW
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.onlyWhen
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.state
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.store.storage.fileStorage
import com.davils.konfig.store.storage.memoryStorage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext

private const val LOCAL: String = "local"
private const val INCLUDE: String = $$"$include:"
private const val PORT_LINE: String = "port: 1"
private const val SYSTEM_YAML: String = "system.yaml"
private const val UI_YAML: String = "ui.yaml"

private const val SERVER_YAML: String = "server.yaml"
private const val BROKEN: String = "port: [broken\n"
private const val EVENTS: Int = 5
private const val BOTH_AND_INCLUDE: Int = 3

private fun MeterRegistry.total(name: String): Double {
    val family = snapshot().family(MetricName.of(name)) ?: return 0.0
    return family.points.sumOf { point -> (point as? SumPoint)?.value ?: (point as? GaugePoint)?.value ?: 0.0 }
}

class VariantsTest : FunSpec({
    coroutineTestScope = true

    context("loading") {
        test("skips a profile whose resource would have no valid name") {
            val long = "a".repeat(StoreLimits.MAX_RESOURCE_NAME_LENGTH - 5) + ".yaml"
            withStore(memoryStorage()) { store ->
                val config = store.opened(SERVER) {
                    scope(ConfigScope.User, long)
                    profiles(LOCAL)
                }
                config.inspect().resources.size shouldBe 1
            }
        }

        test("stops at the first resource it cannot read") {
            val storage = FaultyStorage(memoryStorage())
            storage.reads = { resource ->
                ResourceRead.Failed(StorageFailure.Failed).takeIf { resource == config(SERVER_YAML) }
            }
            withStore(storage) { store ->
                store.open(SERVER) { profiles(LOCAL) }.shouldBeInstanceOf<Opening.Unavailable>()
            }
        }

        test("refuses a glob that climbs out and fails when its directory cannot be listed") {
            val storage = FaultyStorage(memoryStorage())
            storage.put(config(SERVER_YAML), linesOf(INCLUDE, "  - \"../*.yaml\""))
            withStore(storage) { store -> store.open(SERVER).shouldBeInstanceOf<Opening.Invalid>() }
            storage.put(config(SERVER_YAML), linesOf(INCLUDE, "  - \"conf.d/*.yaml\""))
            storage.listings = { _, directory ->
                onlyWhen(isAffected = directory == "conf.d", result = ResourceListing.Failed(StorageFailure.Failed))
            }
            withStore(storage) { store -> store.open(SERVER).shouldBeInstanceOf<Opening.Unavailable>() }
        }

        test("reads a scope of another scheme with its profiles and includes of the same scheme") {
            val scope = CoroutineScope(currentCoroutineContext() + Job())
            val shared = memoryProvider()
            shared.put(path = "app.yaml", text = linesOf(INCLUDE, "  - more.yaml", PORT_LINE))
            shared.put(path = "more.yaml", text = linesOf("host: more.example"))
            shared.put(path = "app.local.yaml", text = linesOf("port: 2"))
            val files = fileSystem(scope) {
                mount(MEMORY) { memory() }
                mount(Scheme.of("shared")) { memory(shared) }
            }
            withStore(fileStorage(files, root = ROOT, state = STATE)) { store ->
                val config = store.opened(SERVER) {
                    scope(ConfigScope.System, "shared://app.yaml") { isReadOnly = true }
                    scope(ConfigScope.User, SERVER_YAML)
                    profiles(LOCAL)
                }
                config.value.value shouldBe Server(port = 2, host = "more.example")
            }
            files.close()
            scope.cancel()
        }
    }

    context("revisions") {
        test("record no backup without a history") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf(PORT_LINE))
            withStore(storage, block = { history { isEnabled = false } }) { store ->
                store.opened(SERVER).backup("label") shouldBe ConfigResult.Unchanged
            }
        }

        test("refuse a downgrade whose migration fails") {
            val failing = configuration<Server>("server") {
                version = 2
                unversioned = 1
                migration(from = 1) {
                    up { }
                    down { error("broken") }
                }
            }
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf($$"$version: 2", PORT_LINE))
            withStore(storage) { store ->
                val config = store.opened(failing)
                config.downgrade(1).shouldBeInstanceOf<ConfigResult.Rejected>()
            }
        }

        test("leave the resources of read-only scopes and includes alone") {
            val storage = memoryStorage()
            storage.put(config(SYSTEM_YAML), linesOf("host: system.example"))
            storage.put(config(SERVER_YAML), linesOf(INCLUDE, "  - base.yaml", PORT_LINE))
            storage.put(config("base.yaml"), linesOf("tags: [a]"))
            withStore(storage) { store ->
                val config = store.opened(SERVER) {
                    scope(ConfigScope.System, SYSTEM_YAML) { isReadOnly = true }
                    scope(ConfigScope.User, SERVER_YAML)
                }
                config.update { server -> server.copy(port = 2) }
                val recorded = config.backup("both").shouldBeInstanceOf<ConfigResult.Recorded>()
                recorded.snapshot.resources shouldHaveSize BOTH_AND_INCLUDE
                storage.put(config(SYSTEM_YAML), linesOf("host: changed.example"))
                config.restore(config.history().last()).shouldBeInstanceOf<ConfigResult.Applied>()
                storage.textOf(config(SYSTEM_YAML)).orEmpty() shouldContain "changed.example"
                config.erase().shouldBeInstanceOf<ConfigResult.Applied>()
                storage.textOf(config("base.yaml")).orEmpty() shouldContain "tags"
                storage.textOf(config(SERVER_YAML)) shouldBe null
            }
        }

        test("are refused on a read-only storage") {
            val storage = FaultyStorage(memoryStorage())
            withStore(storage) { store ->
                val config = store.opened(SERVER)
                storage.isForcedReadOnly = true
                config.erase().shouldBeInstanceOf<ConfigResult.ReadOnly>()
                config.created().shouldBeInstanceOf<ConfigResult.ReadOnly>()
            }
        }

        test("roll back the latest change that was no restore") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf(PORT_LINE))
            withStore(storage) { store ->
                val config = store.opened(SERVER)
                config.backup("kept")
                config.update { server -> server.copy(port = 2) }
                config.rollback().shouldBeInstanceOf<ConfigResult.Applied>()
                config.value.value.port shouldBe 1
            }
        }
    }

    context("telemetry") {
        test("declares its topic, skips a bus without consumers and counts what the bus refuses") {
            val scope = CoroutineScope(currentCoroutineContext() + Job())
            val quiet = testEventBus(scope)
            withStore(memoryStorage(), block = { events = quiet }) { store -> store.opened(WINDOW) }
            (ConfigEvent.TOPIC in quiet) shouldBe true
            val busy = testEventBus(scope)
            busy.declare(ConfigEvent.TOPIC) { bufferCapacity = 1 }
            busy[ConfigEvent.TOPIC].consume("slow") { handle { awaitCancellation() } }
            val registry = meterRegistry()
            withStore(memoryStorage(), block = {
                events = busy
                meters = registry
                isWatching = false
            }) { store -> repeat(EVENTS) { store.opened(WINDOW) } }
            (registry.total("konfig.rejected_events") > 0.0) shouldBe true
            scope.cancel()
        }

        test("counts recoveries and quarantines") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), BROKEN)
            storage.put(
                state("server/journal"),
                "id: [broken",
            )
            val registry = meterRegistry()
            withStore(storage, block = { meters = registry }) { store ->
                store.opened(SERVER) { onCorrupt = OnCorrupt.Quarantine }
            }
            registry.total("konfig.recoveries") shouldBe 1.0
            registry.total("konfig.quarantines") shouldBe 2.0
        }
    }

    context("sections") {
        test("are reset in a resource whose root keys are no plain text") {
            val storage = memoryStorage()
            storage.put(config(UI_YAML), linesOf("? [complex]", ": 1", "window: 5"))
            withStore(storage) { store ->
                store.opened(WINDOW) {
                    scope(ConfigScope.User, UI_YAML) { at = JsonPointer.of("window") }
                    onCorrupt = OnCorrupt.Reset
                }
            }
            storage.textOf(config(UI_YAML)).orEmpty() shouldContain "complex"
            emptyList<Int>().shouldBeEmpty()
        }
    }
})
