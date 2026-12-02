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
import com.davils.konfetti.testing.testEventBus
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.configuration
import com.davils.konfig.core.layer.LayerRole
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.fixture.FaultyStorage
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.SERVER_V2
import com.davils.konfig.store.fixture.Server
import com.davils.konfig.store.fixture.WINDOW
import com.davils.konfig.store.fixture.Window
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.onlyWhen
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.optionsOf
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.state
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.history.HistoryBuilder
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.store.storage.memoryStorage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val WINDOW_KEY: String = "window"
private const val PORT_LINE: String = "port: 1"
private const val SYSTEM_YAML: String = "system.yaml"
private const val VERSION_TWO: String = $$"$version: 2"
private const val A_YAML: String = "a.yaml"

private const val SERVER_YAML: String = "server.yaml"
private const val UI_YAML: String = "ui.yaml"
private const val BROKEN: String = "port: [broken\n"
private const val MANIFEST: String = "server/manifest"
private const val RENDERED: Int = 3

private fun snapshotOf(id: String, resource: String, blob: String?): String = linesOf(
    "  - id: $id",
    "    at: 1",
    "    cause: Updated",
    "    label: null",
    "    version: 1",
    "    resources:",
    "      - resource: $resource",
    "        blob: ${blob ?: "null"}",
    "        size: 0",
).trimEnd()

private fun manifestOf(vararg snapshots: String): String = linesOf("snapshots:", *snapshots)

private fun blobOf(text: String): String = "server/blobs/1-${ResourceStamp.of(text)}"

class CornerCasesTest : FunSpec({
    coroutineTestScope = true

    context("the restore of a corrupt resource") {
        test("skips snapshots without a good text of the resource") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), BROKEN)
            storage.put(state(blobOf(BROKEN)), BROKEN)
            storage.put(
                state(MANIFEST),
                manifestOf(
                    snapshotOf(id = "a", resource = SERVER_YAML, blob = null),
                    snapshotOf(id = "b", resource = SERVER_YAML, blob = blobOf(BROKEN)),
                    snapshotOf(id = "c", resource = SERVER_YAML, blob = blobOf("gone")),
                    snapshotOf(id = "d", resource = "other.yaml", blob = null),
                ),
            )
            withStore(storage) { store ->
                store.open(SERVER) { onCorrupt = OnCorrupt.Restore }.shouldBeInstanceOf<Opening.Corrupt>()
            }
        }

        test("skips a snapshot of a resource without the part of the configuration") {
            val storage = memoryStorage()
            val other = linesOf("editor:", "  font: serif")
            storage.put(config(UI_YAML), linesOf("window: [broken", "editor: {}"))
            storage.put(state("window/blobs/1-${ResourceStamp.of(other)}"), other)
            storage.put(
                state("window/manifest"),
                manifestOf(
                    snapshotOf(id = "a", resource = UI_YAML, blob = "window/blobs/1-${ResourceStamp.of(other)}"),
                ),
            )
            withStore(storage) { store ->
                val opening = store.open(WINDOW) {
                    scope(ConfigScope.User, UI_YAML) { at = JsonPointer.of(WINDOW_KEY) }
                    onCorrupt = OnCorrupt.Restore
                }
                opening.shouldBeInstanceOf<Opening.Corrupt>()
            }
        }
    }

    context("the history") {
        test("fails a restore whose kept text has no valid name") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf(PORT_LINE))
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                storage.put(
                    state(MANIFEST),
                    manifestOf(snapshotOf(id = "a", resource = SERVER_YAML, blob = "\"bad name\"")),
                )
                config.restore(config.history().single()) shouldBe ConfigResult.Failed(null, StorageFailure.Corrupt)
            }
        }

        test("keeps collecting nothing when its directories cannot be listed and keeps texts of no date") {
            val storage = FaultyStorage(memoryStorage())
            storage.put(config(SERVER_YAML), linesOf(PORT_LINE))
            storage.put(state("server/blobs/undated"), "kept")
            withStore(storage, block = {
                isWatching = false
                history { grace = Duration.ZERO }
            }) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 2) }
                storage.listings = { area, directory ->
                    onlyWhen(
                        isAffected = area == ResourceArea.State && directory == "server",
                        result = ResourceListing.Failed(StorageFailure.Failed),
                    )
                }
                config.update { server -> server.copy(port = 3) }.shouldBeInstanceOf<ConfigResult.Applied>()
                storage.listings = { area, directory ->
                    onlyWhen(
                        isAffected = area == ResourceArea.State && directory == "server/blobs",
                        result = ResourceListing.Failed(StorageFailure.Failed),
                    )
                }
                config.update { server -> server.copy(port = 4) }.shouldBeInstanceOf<ConfigResult.Applied>()
                storage.listings = { _, _ -> null }
                config.update { server -> server.copy(port = 5) }.shouldBeInstanceOf<ConfigResult.Applied>()
            }
            storage.textOf(state("server/blobs/undated")) shouldBe "kept"
        }

        test("fails a write whose journal conflicts") {
            val storage = FaultyStorage(memoryStorage())
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                storage.writes = { resource -> ResourceWrite.Conflict.takeIf { resource == state("server/journal") } }
                config.update { server -> server.copy(port = 2) } shouldBe
                    ConfigResult.Failed("server/journal", StorageFailure.Failed)
            }
        }

        test("rolls back past backups and restores a part that did not exist by removing it") {
            val storage = memoryStorage()
            storage.put(config(UI_YAML), linesOf("editor:", "  font: serif"))
            withStore(storage, block = { isWatching = false }) { store ->
                val window = store.opened(
                    WINDOW,
                ) { scope(ConfigScope.User, UI_YAML) { at = JsonPointer.of(WINDOW_KEY) } }
                window.update { value -> value.copy(width = 1) }
                window.backup("after")
                window.rollback().shouldBeInstanceOf<ConfigResult.Applied>()
                window.value.value shouldBe Window()
                storage.textOf(config(UI_YAML)).orEmpty() shouldNotContain WINDOW_KEY
            }
        }

        test("restores only the resources of the configuration it belongs to") {
            val storage = memoryStorage()
            withStore(storage, block = { isWatching = false }) { store ->
                val other = store.opened(SERVER) { scope(ConfigScope.User, "other.yaml") }
                other.update { server -> server.copy(port = 2) }
                val snapshot = other.history().single()
                val config = store.opened(SERVER)
                config.restore(snapshot) shouldBe ConfigResult.Unchanged
            }
        }
    }

    context("downgrades, erasures and creations") {
        test("leave read-only and missing resources alone") {
            val storage = memoryStorage()
            storage.put(config(SYSTEM_YAML), linesOf(VERSION_TWO, "host: system.example"))
            storage.put(config(SERVER_YAML), linesOf(VERSION_TWO, PORT_LINE))
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER_V2) {
                    scope(ConfigScope.System, SYSTEM_YAML) { isReadOnly = true }
                    scope(ConfigScope.User, SERVER_YAML)
                    scope(ConfigScope.Workspace, "workspace.yaml")
                    writeTo = ConfigScope.User
                }
                config.inspect().resources.map { resource -> resource.role } shouldContain LayerRole.Root
                config.created() shouldBe ConfigResult.Unchanged
                config.erase().shouldBeInstanceOf<ConfigResult.Applied>()
                storage.textOf(config(SYSTEM_YAML)).orEmpty() shouldContain "system.example"
            }
            storage.put(config(SERVER_YAML), linesOf(VERSION_TWO, PORT_LINE))
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER_V2) {
                    scope(ConfigScope.System, SYSTEM_YAML) { isReadOnly = true }
                    scope(ConfigScope.User, SERVER_YAML)
                    scope(ConfigScope.Workspace, "workspace.yaml")
                    writeTo = ConfigScope.User
                }
                config.downgrade(1).shouldBeInstanceOf<ConfigResult.Applied>()
                storage.textOf(config(SYSTEM_YAML)).orEmpty() shouldContain VERSION_TWO
            }
        }

        test("keep a migrated read-only text as it is") {
            val storage = memoryStorage()
            storage.put(config(SYSTEM_YAML), linesOf("address: system.example"))
            withStore(storage) { store ->
                store.opened(SERVER_V2) { scope(ConfigScope.System, SYSTEM_YAML) { isReadOnly = true } }
            }
            storage.textOf(config(SYSTEM_YAML)).orEmpty() shouldContain "address"
        }
    }

    context("coalesced writes") {
        test("refuse an invalid value at once and wait for a quiet moment across several updates") {
            val strict = configuration<Server>("server") {
                validation { server -> if (server.port < 1) fail("must be positive") }
            }
            val storage = memoryStorage()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(strict) {
                    coalescing {
                        debounce = QUIET
                        maxDelay = 1.seconds
                    }
                }
                config.update { server -> server.copy(port = 0) }.shouldBeInstanceOf<ConfigResult.Rejected>()
                config.update { server -> server.copy(port = 1) }
                delay(QUIET / 2)
                config.update { server -> server.copy(port = 2) }
                delay(QUIET / 2)
                storage.textOf(config(SERVER_YAML)) shouldBe null
                config.update { server -> server.copy(port = RENDERED) }
                config.close()
                storage.textOf(config(SERVER_YAML)).orEmpty() shouldContain "port: $RENDERED"
            }
        }
    }

    context("descriptions") {
        test("show what they hold") {
            val options = optionsOf { writeTo = ConfigScope.User }
            options.toString() shouldContain "writeTo=user"
            val readOnly = optionsOf { scope(ConfigScope.User, A_YAML) { isReadOnly = true } }
            readOnly.toString() shouldContain "writeTo=none"
            withStore(memoryStorage()) { store ->
                val opening = store.open(SERVER)
                opening.toString() shouldContain "Opened(server"
                ConfigResult.Rejected(emptyList()).toString() shouldBe "Rejected(diagnostics=0)"
            }
            val inspected = InspectedResource(
                name = "a",
                scope = ConfigScope.User,
                profile = null,
                role = LayerRole.Root,
                at = JsonPointer.ROOT,
                version = 1,
                isPresent = true,
                isWritable = true,
                isNewer = false,
            )
            inspected.toString() shouldContain "version=1"
        }

        test("validate the lower bounds of their limits") {
            val history = HistoryBuilder()
                .apply { maxSize = 0L }
            history.validate().isValid shouldBe false
            val secrets = SecretsBuilder().apply { timeout = Duration.ZERO }
            secrets.validate().isValid shouldBe false
            ConfigurationLimits.MAX_SECRET_TIMEOUT.isPositive() shouldBe true
        }
    }

    context("the memory storage") {
        test("lists no resource of another scheme") {
            val storage = memoryStorage()
            storage.put(config("system://a.yaml"), "a: 1\n")
            storage.put(config(A_YAML), "a: 1\n")
            storage.list(ResourceArea.Config, "") shouldBe ResourceListing.Listed(listOf(A_YAML))
        }
    }

    context("events") {
        test("are counted as refused without meters as well") {
            val scope = CoroutineScope(currentCoroutineContext() + Job())
            val busy = testEventBus(scope)
            busy.declare(ConfigEvent.TOPIC) { bufferCapacity = 1 }
            busy[ConfigEvent.TOPIC].consume("slow") { handle { awaitCancellation() } }
            withStore(memoryStorage(), block = {
                events = busy
                isWatching = false
            }) { store -> repeat(RENDERED) { store.opened(WINDOW) } }
            scope.cancel()
        }
    }
})

private val QUIET: Duration = 200.milliseconds
