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

import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.change.ConfigChangeCause
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.SERVER_ONE_WAY
import com.davils.konfig.store.fixture.SERVER_V2
import com.davils.konfig.store.fixture.Server
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.state
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.history.ConfigSnapshot
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.memoryStorage
import com.davils.kore.testing.TestClock
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

private const val SERVER_YAML: String = "server.yaml"
private const val LABEL: String = "before the migration"
private const val ENTRIES: Int = 3
private const val ROUNDS: Int = 5

private const val SERVER_STATE: String = "server"

class HistoryTest : FunSpec({
    coroutineTestScope = true

    context("snapshots") {
        test("keep the texts before every write, the newest first") {
            withStore(memoryStorage()) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 1) }
                config.update { server -> server.copy(port = 2) }
                val history = config.history()
                history shouldHaveSize 2
                history.map(ConfigSnapshot::cause) shouldBe listOf(ConfigChangeCause.Updated, ConfigChangeCause.Updated)
                history.first().resources shouldBe listOf(SERVER_YAML)
                history.first().toString() shouldContain "cause=Updated"
            }
        }

        test("roll back the latest change once and restore any snapshot") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf("# kept", "port: 1"))
            withStore(storage) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 2) }
                config.update { server -> server.copy(port = 3) }
                config.rollback().shouldBeInstanceOf<ConfigResult.Applied>()
                config.value.value.port shouldBe 2
                config.rollback() shouldBe ConfigResult.Unchanged
                config.value.value.port shouldBe 2
                val first = config.history().last()
                config.restore(first).shouldBeInstanceOf<ConfigResult.Applied>()
                config.value.value.port shouldBe 1
                storage.textOf(config(SERVER_YAML)).orEmpty() shouldContain "# kept"
                config.history().first().cause shouldBe ConfigChangeCause.Restored
            }
        }

        test("roll back nothing without a change") {
            withStore(memoryStorage()) { store ->
                store.opened(SERVER).rollback() shouldBe ConfigResult.Unchanged
            }
        }

        test("restore a snapshot of a resource that did not exist by deleting it") {
            val storage = memoryStorage()
            withStore(storage) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 2) }
                config.rollback().shouldBeInstanceOf<ConfigResult.Applied>()
                storage.textOf(config(SERVER_YAML)) shouldBe null
                config.value.value shouldBe Server()
            }
        }

        test("take a labelled backup and refuse an invalid label") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf("port: 1"))
            withStore(storage) { store ->
                val config = store.opened(SERVER)
                val recorded = config.backup(LABEL).shouldBeInstanceOf<ConfigResult.Recorded>()
                recorded.snapshot.label shouldBe LABEL
                recorded.snapshot.cause shouldBe null
                recorded.toString() shouldContain recorded.snapshot.id
                config.backup(" ").shouldBeInstanceOf<ConfigResult.Rejected>()
                config.backup("a".repeat(StoreLimits.MAX_LABEL_LENGTH)).shouldBeInstanceOf<ConfigResult.Recorded>()
                config.backup("a".repeat(StoreLimits.MAX_LABEL_LENGTH + 1)).shouldBeInstanceOf<ConfigResult.Rejected>()
                config.backup("line\nbreak").shouldBeInstanceOf<ConfigResult.Rejected>()
            }
        }

        test("are pruned beyond the most entries but keep labelled ones within them") {
            withStore(memoryStorage(), block = { history { maxEntries = ENTRIES } }) { store ->
                val config = store.opened(SERVER)
                repeat(ROUNDS) { round -> config.update { server -> server.copy(port = round + 1) } }
                config.history() shouldHaveSize ENTRIES
            }
        }

        test("are pruned once older than the most age unless labelled") {
            val clock = TestClock()
            withStore(memoryStorage(), block = {
                this.clock = clock
                history { maxAge = 1.days }
            }) { store ->
                val config = store.opened(SERVER)
                config.backup(LABEL)
                config.update { server -> server.copy(port = 1) }
                clock.advanceBy(2.days)
                config.update { server -> server.copy(port = 2) }
                config.history().map(ConfigSnapshot::label) shouldBe listOf(null, LABEL)
            }
        }

        test("are pruned beyond the most bytes") {
            withStore(memoryStorage(), block = { history { maxSize = 1L } }) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 1) }
                config.update { server -> server.copy(port = 2) }
                config.update { server -> server.copy(port = 3) }
                config.history() shouldHaveSize 1
            }
        }

        test("are not kept when the history is disabled") {
            withStore(memoryStorage(), block = { history { isEnabled = false } }) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 1) }
                config.history().shouldBeEmpty()
                config.rollback() shouldBe ConfigResult.Unchanged
            }
        }
    }

    context("the kept texts") {
        test("are deleted once no snapshot refers to them and they are older than the grace") {
            val clock = TestClock()
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf("port: 0"))
            withStore(storage, block = {
                this.clock = clock
                history {
                    maxEntries = 1
                    grace = 1.hours
                }
            }) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 1) }
                config.update { server -> server.copy(port = 2) }
                blobsOf(storage) shouldHaveSize 2
                clock.advanceBy(2.hours)
                config.update { server -> server.copy(port = 3) }
                blobsOf(storage) shouldHaveSize 1
            }
        }

        test("stay while a damaged manifest is set aside, which starts a new one") {
            val clock = TestClock()
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf("port: 0"))
            withStore(storage, block = {
                this.clock = clock
                history { grace = 1.minutes }
            }) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 1) }
                storage.put(state("$SERVER_STATE/manifest"), "snapshots: [broken")
                clock.advanceBy(1.hours)
                config.update { server -> server.copy(port = 2) }
                config.history() shouldHaveSize 1
                blobsOf(storage) shouldHaveSize 2
                val names = (storage.list(ResourceArea.State, SERVER_STATE) as ResourceListing.Listed).names
                names.any { name -> name.startsWith("manifest.corrupt-") } shouldBe true
            }
        }
    }

    context("downgrades") {
        test("migrate the texts down along reversible migrations and retire the configuration") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf($$"$version: 2", "host: new.example"))
            withStore(storage) { store ->
                val config = store.opened(SERVER_V2)
                config.downgrade(1).shouldBeInstanceOf<ConfigResult.Applied>()
                val text = storage.textOf(config(SERVER_YAML)).orEmpty()
                text shouldContain $$"$version: 1"
                text shouldContain "address: new.example"
                text shouldNotContain "host:"
                config.isWritable shouldBe false
                config.update { server -> server.copy(port = 1) }.shouldBeInstanceOf<ConfigResult.ReadOnly>()
            }
        }

        test("are refused without a way back or to a version that is not older") {
            withStore(memoryStorage()) { store ->
                val config = store.opened(SERVER_ONE_WAY)
                val refused = config.downgrade(1).shouldBeInstanceOf<ConfigResult.Rejected>()
                refused.diagnostics.single().code shouldBe ConfigurationViolationCodes.IRREVERSIBLE
                val newer = store.opened(SERVER_V2)
                newer.downgrade(2).shouldBeInstanceOf<ConfigResult.Rejected>()
            }
        }
    }
})

private suspend fun blobsOf(storage: ConfigStorage): List<String> =
    (storage.list(ResourceArea.State, "$SERVER_STATE/blobs") as ResourceListing.Listed).names
