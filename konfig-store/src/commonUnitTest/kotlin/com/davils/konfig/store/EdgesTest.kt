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
import com.davils.konfig.core.change.ConfigChangeCause
import com.davils.konfig.core.configuration
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.core.policy.OnPlaintextSecret
import com.davils.konfig.core.secret.Secret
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
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.state
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.store.storage.memoryStorage
import com.davils.kore.testing.TestClock
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.yield
import kotlin.time.Duration.Companion.seconds

private const val PORT_LINE: String = "port: 1"
private const val SERVER_ID: String = "server"
private const val BASE_YAML: String = "base.yaml"
private const val HOSTS: String = "hosts"
private const val ALPHA: String = "alpha"

private const val SERVER_YAML: String = "server.yaml"
private const val UI_YAML: String = "ui.yaml"
private const val BROKEN: String = "port: [broken\n"
private val FAILED: ResourceWrite = ResourceWrite.Failed(StorageFailure.Failed)
private val WINDOW_AT: JsonPointer = JsonPointer.of("window")

class EdgesTest : FunSpec({
    coroutineTestScope = true

    context("the store") {
        test("opens as many configurations as allowed and refuses one more") {
            withStore(memoryStorage(), block = { isWatching = false }) { store ->
                repeat(StoreLimits.MAX_OPEN) { store.opened(WINDOW) }
                store.configs shouldHaveSize StoreLimits.MAX_OPEN
                store.open(WINDOW) shouldBe Opening.Unavailable(null, StorageFailure.TooMany)
            }
        }

        test("refuses an opening of a resource it cannot read") {
            val storage = FaultyStorage(memoryStorage())
            storage.reads = { resource ->
                onlyWhen(
                    isAffected = resource == config(SERVER_YAML),
                    result = ResourceRead.Failed(StorageFailure.Failed),
                )
            }
            withStore(
                storage,
            ) { store -> store.open(SERVER) shouldBe Opening.Unavailable(SERVER_YAML, StorageFailure.Failed) }
            storage.reads = { resource -> ResourceRead.TooLarge(1L).takeIf { resource == config(SERVER_YAML) } }
            withStore(storage) { store ->
                val invalid = store.open(SERVER).shouldBeInstanceOf<Opening.Invalid>()
                invalid.diagnostics.single().code shouldBe StoreViolationCodes.TOO_LARGE
            }
        }

        test("reads a resource of the largest size and refuses a larger one") {
            val storage = memoryStorage()
            val text = linesOf(PORT_LINE)
            storage.put(config(SERVER_YAML), text)
            withStore(storage, block = { maxResourceSize = text.length.toLong() }) { store ->
                store.opened(SERVER)
            }
            withStore(storage, block = { maxResourceSize = text.length - 1L }) { store ->
                store.open(SERVER).shouldBeInstanceOf<Opening.Invalid>()
            }
        }

        test("refuses a text longer than its definition allows") {
            val short = configuration<Server>(SERVER_ID) { limits { maxTextLength = 4 } }
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf(PORT_LINE))
            withStore(storage) { store -> store.open(short).shouldBeInstanceOf<Opening.Invalid>() }
        }

        test("refuses a migration that fails") {
            val failing = configuration<Server>(SERVER_ID) {
                version = 2
                unversioned = 1
                migration(from = 1) { up { error("broken") } }
            }
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf(PORT_LINE))
            withStore(storage) { store -> store.open(failing).shouldBeInstanceOf<Opening.Invalid>() }
        }

        test("describes itself") {
            withStore(memoryStorage()) { store ->
                store.opened(SERVER).definition shouldBe SERVER
                store.toString() shouldContain "open=1"
                store.configuration.toString() shouldContain "storage=memory"
                store.configuration.storage.kind shouldBe "memory"
            }
        }
    }

    context("a configuration") {
        test("refuses every write of a read-only storage") {
            val storage = FaultyStorage(memoryStorage())
            storage.put(config(SERVER_YAML), linesOf(PORT_LINE))
            withStore(storage) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 2) }
                val snapshot = config.history().single()
                storage.isForcedReadOnly = true
                config.reset(JsonPointer.of("port")).shouldBeInstanceOf<ConfigResult.ReadOnly>()
                config.restore(snapshot).shouldBeInstanceOf<ConfigResult.ReadOnly>()
                config.downgrade(0).shouldBeInstanceOf<ConfigResult.Rejected>()
                val newer = store.opened(SERVER_V2) { onNewer = OnNewer.ReadOnly }
                newer.downgrade(1).shouldBeInstanceOf<ConfigResult.ReadOnly>()
            }
        }

        test("refuses a plain secret under the policy that refuses it") {
            val refusing = configuration<Server>(
                SERVER_ID,
            ) { policies { onPlaintextSecret = OnPlaintextSecret.Refuse } }
            withStore(memoryStorage()) { store ->
                val config = store.opened(refusing)
                val secret = Secret("plain")
                config.update { server -> server.copy(password = secret) }.shouldBeInstanceOf<ConfigResult.Rejected>()
            }
        }

        test("fails a write over a resource that became too large or conflicts") {
            val storage = FaultyStorage(memoryStorage())
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                storage.reads = { resource -> ResourceRead.TooLarge(1L).takeIf { resource == config(SERVER_YAML) } }
                config.update { server ->
                    server.copy(
                        port = 2,
                    )
                } shouldBe ConfigResult.Failed(SERVER_YAML, StorageFailure.TooLarge)
                storage.reads = { null }
                storage.writes = { resource -> ResourceWrite.Conflict.takeIf { resource == config(SERVER_YAML) } }
                config.update { server -> server.copy(port = 2) } shouldBe ConfigResult.Conflict(SERVER_YAML)
            }
        }

        test("fails a write and a backup when the journal left before cannot be read") {
            val storage = FaultyStorage(memoryStorage())
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                storage.reads = { resource ->
                    onlyWhen(
                        isAffected = resource == state("server/journal"),
                        result = ResourceRead.Failed(StorageFailure.Failed),
                    )
                }
                config.update { server -> server.copy(port = 2) }.shouldBeInstanceOf<ConfigResult.Failed>()
                config.backup("label").shouldBeInstanceOf<ConfigResult.Failed>()
                storage.reads = { null }
                storage.put(config(SERVER_YAML), linesOf(PORT_LINE))
                config.reload()
                storage.writes = { resource -> FAILED.takeIf { "blobs" in resource.name } }
                config.backup("label").shouldBeInstanceOf<ConfigResult.Failed>()
            }
        }

        test("reports a newer, an invalid and an unreadable resource on a reload") {
            val storage = FaultyStorage(memoryStorage())
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                storage.put(config(SERVER_YAML), linesOf($$"$version: 9"))
                config.reload().shouldBeInstanceOf<ConfigResult.ReadOnly>()
                storage.put(config(SERVER_YAML), linesOf("port: many"))
                config.reload().shouldBeInstanceOf<ConfigResult.Rejected>()
                storage.reads = { resource ->
                    onlyWhen(
                        isAffected = resource == config(SERVER_YAML),
                        result = ResourceRead.Failed(StorageFailure.Failed),
                    )
                }
                config.reload() shouldBe ConfigResult.Failed(SERVER_YAML, StorageFailure.Failed)
                config.inspect().isDegraded shouldBe true
            }
        }

        test("stays degraded while it cannot read what it follows") {
            val storage = FaultyStorage(memoryStorage())
            withStore(storage) { store ->
                val config = store.opened(SERVER)
                storage.reads = { resource ->
                    onlyWhen(
                        isAffected = resource == config(SERVER_YAML),
                        result = ResourceRead.Failed(StorageFailure.Failed),
                    )
                }
                storage.put(config(SERVER_YAML), linesOf("port: 3"))
                delay(1.seconds)
                config.isDegraded shouldBe true
            }
        }

        test("stops following once it was downgraded") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf($$"$version: 2", "host: a.example"))
            withStore(storage) { store ->
                val config = store.opened(SERVER_V2)
                config.downgrade(1).shouldBeInstanceOf<ConfigResult.Applied>()
                storage.put(config(SERVER_YAML), linesOf($$"$version: 2", "host: b.example"))
                delay(1.seconds)
                config.value.value.host shouldBe "a.example"
                config.reload().shouldBeInstanceOf<ConfigResult.Applied>()
            }
        }

        test("rolls nothing back when only restores were written") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf(PORT_LINE))
            withStore(storage) { store ->
                val config = store.opened(SERVER)
                config.backup("kept").shouldBeInstanceOf<ConfigResult.Recorded>()
                config.update { server -> server.copy(port = 2) }
                config.restore(config.history().last()).shouldBeInstanceOf<ConfigResult.Applied>()
                config.history().first().cause shouldBe ConfigChangeCause.Restored
            }
        }

        test("hands out the pending value of a coalesced update across a reload") {
            withStore(memoryStorage(), block = { isWatching = false }) { store ->
                val config = store.opened(SERVER) { coalescing { debounce = 1.seconds } }
                config.update { server -> server.copy(port = 2) }
                config.reload()
                config.value.value.port shouldBe 2
                val secret = Secret("x")
                config.update { server -> server.copy(password = secret) }.shouldBeInstanceOf<ConfigResult.Applied>()
                config.flush().shouldBeInstanceOf<ConfigResult.Applied>()
            }
        }

        test("signals a collector that falls behind with a resynchronisation") {
            withStore(memoryStorage(), block = {
                isWatching = false
                changeBuffer = 1
            }) { store ->
                val config = store.opened(SERVER)
                coroutineScope {
                    val first = async { config.changes.first() }
                    yield()
                    config.update { server -> server.copy(port = 2) }
                    config.update { server -> server.copy(port = 3) }
                    config.update { server -> server.copy(port = 4) }
                    first.await().shouldBeInstanceOf<ConfigUpdate.Changed>()
                }
            }
        }

        test("closes its open collectors") {
            withStore(memoryStorage(), block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                coroutineScope {
                    val collected = async { config.changes.toList() }
                    yield()
                    config.close()
                    collected.await().shouldBeEmpty()
                }
            }
        }
    }

    context("several configurations in one resource") {
        test("erase, create and restore only their own part") {
            val storage = memoryStorage()
            storage.put(config(UI_YAML), linesOf("window:", "  width: 1", "editor:", "  font: serif"))
            withStore(storage, block = { isWatching = false }) { store ->
                val window = store.opened(WINDOW) { scope(ConfigScope.User, UI_YAML) { at = WINDOW_AT } }
                window.update { value -> value.copy(width = 2) }
                window.erase().shouldBeInstanceOf<ConfigResult.Applied>()
                storage.textOf(config(UI_YAML)).orEmpty() shouldNotContain "width"
                window.created().shouldBeInstanceOf<ConfigResult.Applied>()
                storage.textOf(config(UI_YAML)).orEmpty() shouldContain "window:"
                window.created() shouldBe ConfigResult.Unchanged
                window.restore(window.history().last()).shouldBeInstanceOf<ConfigResult.Applied>()
                window.value.value shouldBe Window(width = 1)
                storage.textOf(config(UI_YAML)).orEmpty() shouldContain "font: serif"
            }
        }
    }

    context("a corrupt resource") {
        test("is not repaired on a read-only storage, in an include or when moving it aside fails") {
            val storage = FaultyStorage(memoryStorage())
            storage.put(config(SERVER_YAML), BROKEN)
            storage.isForcedReadOnly = true
            withStore(storage) { store ->
                store.open(SERVER) { onCorrupt = OnCorrupt.Reset }.shouldBeInstanceOf<Opening.Corrupt>()
            }
            storage.isForcedReadOnly = null
            storage.put(config(SERVER_YAML), linesOf($$"$include:", "  - base.yaml"))
            storage.put(config(BASE_YAML), BROKEN)
            withStore(storage) { store ->
                store.open(SERVER) { onCorrupt = OnCorrupt.Reset }.shouldBeInstanceOf<Opening.Corrupt>()
                store.open(SERVER) { onCorrupt = OnCorrupt.Restore }.shouldBeInstanceOf<Opening.Corrupt>()
            }
            storage.locks = { resource ->
                onlyWhen(
                    isAffected = resource == config(BASE_YAML),
                    result = ResourceLocking.Failed(StorageFailure.Locked),
                )
            }
            withStore(storage) { store ->
                store.open(SERVER) { onCorrupt = OnCorrupt.Quarantine }.shouldBeInstanceOf<Opening.Corrupt>()
            }
            storage.locks = { null }
            storage.deletes = { resource -> FAILED.takeIf { resource == config(BASE_YAML) } }
            withStore(storage) { store ->
                store.open(SERVER) { onCorrupt = OnCorrupt.Quarantine }.shouldBeInstanceOf<Opening.Corrupt>()
            }
        }

        test("is moved aside under as many names as allowed and no more") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), BROKEN)
            repeat(StoreLimits.MAX_QUARANTINE_ATTEMPTS - 1) { attempt ->
                val suffix = "-${attempt + 1}".takeIf { attempt > 0 }.orEmpty()
                storage.put(config("server.corrupt-0$suffix.yaml"), "taken")
            }
            withStore(storage, block = { clock = TestClock() }) { store ->
                store.opened(SERVER) { onCorrupt = OnCorrupt.Quarantine }
            }
            storage.put(config(SERVER_YAML), BROKEN)
            withStore(storage, block = { clock = TestClock() }) { store ->
                store.open(SERVER) { onCorrupt = OnCorrupt.Quarantine }.shouldBeInstanceOf<Opening.Corrupt>()
            }
        }
    }

    context("a collection") {
        test("opens as many items as allowed and refuses the next") {
            val storage = memoryStorage()
            repeat(StoreLimits.MAX_COLLECTION_ITEMS + 1) { index -> storage.put(config("hosts/h$index.yaml"), "{}\n") }
            withStore(storage, block = { isWatching = false }) { store ->
                val hosts = store.collection(WINDOW, HOSTS)
                hosts.items.value.size shouldBe StoreLimits.MAX_COLLECTION_ITEMS
                hosts.refused.value.values
                    .single()
                    .shouldBeInstanceOf<Opening.Unavailable>()
                    .failure shouldBe
                    StorageFailure.TooMany
                val refused = hosts.refused.value.keys
                    .single()
                hosts.put(refused, Window()) shouldBe ConfigResult.Failed(refused, StorageFailure.TooMany)
                hosts.close()
            }
        }

        test("keeps an item it cannot delete and fails when its directory cannot be listed") {
            val storage = FaultyStorage(memoryStorage())
            withStore(storage, block = { isWatching = false }) { store ->
                val hosts = store.collection(WINDOW, HOSTS)
                hosts.put(ALPHA, Window(width = 1)).shouldBeInstanceOf<ConfigResult.Applied>()
                storage.deletes = { resource -> FAILED.takeIf { resource == config("hosts/alpha.yaml") } }
                hosts.remove(ALPHA).shouldBeInstanceOf<ConfigResult.Failed>()
                hosts.items.value.keys shouldBe setOf(ALPHA)
                storage.listings = { _, directory ->
                    onlyWhen(isAffected = directory == HOSTS, result = ResourceListing.Failed(StorageFailure.Failed))
                }
                hosts.refresh() shouldBe ConfigResult.Failed(HOSTS, StorageFailure.Failed)
                hosts.close()
                hosts.items.value.keys
                    .shouldBeEmpty()
            }
        }
    }
})
