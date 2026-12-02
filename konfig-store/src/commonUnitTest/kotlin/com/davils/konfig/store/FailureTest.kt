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

import com.davils.konfig.core.configuration
import com.davils.konfig.core.policy.OnInvalid
import com.davils.konfig.core.policy.OnUnknown
import com.davils.konfig.store.fixture.FaultyStorage
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.SERVER_V2
import com.davils.konfig.store.fixture.Server
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.onlyWhen
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.state
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.valueOf
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.store.storage.memoryStorage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf

private const val BLOBS: String = "blobs"
private const val SERVER_ID: String = "server"

private const val SERVER_YAML: String = "server.yaml"
private const val JOURNAL: String = "server/journal"
private const val MANIFEST: String = "server/manifest"
private const val LOCKED: String = "server/lock"
private val SEED: String = linesOf("port: 1")
private val FAILED: ResourceWrite = ResourceWrite.Failed(StorageFailure.Failed)

private fun seeded(): FaultyStorage = FaultyStorage(memoryStorage())

private suspend fun FaultyStorage.withSeed(): FaultyStorage {
    put(config(SERVER_YAML), SEED)
    return this
}

private fun journalOf(entries: String, isCommitted: Boolean = false): String = linesOf(
    "id: j",
    "cause: Updated",
    "isCommitted: $isCommitted",
    "entries:",
    entries,
    "snapshot: null",
)

private fun entryOf(resource: String, before: String, after: String, blob: String = "null"): String = linesOf(
    "  - resource: $resource",
    "    before: $before",
    "    after: $after",
    "    blob: $blob",
).trimEnd()

private val TAMPERED: ResourceRead = ResourceRead.Present("tampered", ResourceStamp.of("tampered"))

class FailureTest : FunSpec({
    coroutineTestScope = true

    context("a write") {
        test("fails without the lock of the state or of a resource and writes nothing") {
            val storage = seeded().withSeed()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                storage.locks = { resource ->
                    ResourceLocking.Failed(StorageFailure.Locked).takeIf { resource == state(LOCKED) }
                }
                config.update { server -> server.copy(port = 2) } shouldBe
                    ConfigResult.Failed(LOCKED, StorageFailure.Locked)
                storage.locks = { resource ->
                    ResourceLocking.Failed(StorageFailure.Locked).takeIf { resource == config(SERVER_YAML) }
                }
                config.update { server -> server.copy(port = 2) } shouldBe
                    ConfigResult.Failed(SERVER_YAML, StorageFailure.Locked)
                storage.textOf(config(SERVER_YAML)) shouldBe SEED
            }
        }

        test("fails when a text cannot be read, a kept text or the journal cannot be written") {
            val storage = seeded().withSeed()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                storage.reads = { resource ->
                    onlyWhen(
                        isAffected = resource == config(SERVER_YAML),
                        result = ResourceRead.Failed(StorageFailure.Unavailable),
                    )
                }
                config.update { server -> server.copy(port = 2) }.shouldBeInstanceOf<ConfigResult.Failed>()
                storage.reads = { null }
                storage.writes = { resource -> FAILED.takeIf { BLOBS in resource.name } }
                config.update { server -> server.copy(port = 2) }.shouldBeInstanceOf<ConfigResult.Failed>()
                storage.writes = { resource -> ResourceWrite.Conflict.takeIf { BLOBS in resource.name } }
                config.update { server -> server.copy(port = 2) }.shouldBeInstanceOf<ConfigResult.Failed>()
                storage.writes = { resource -> FAILED.takeIf { resource == state(JOURNAL) } }
                config.update { server ->
                    server.copy(
                        port = 2,
                    )
                } shouldBe ConfigResult.Failed(JOURNAL, StorageFailure.Failed)
                storage.textOf(config(SERVER_YAML)) shouldBe SEED
            }
        }

        test("undoes what it wrote when a resource fails, also when the commit marker fails") {
            val storage = seeded().withSeed()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                storage.writes = { resource -> FAILED.takeIf { resource == config(SERVER_YAML) } }
                config.update { server ->
                    server.copy(
                        port = 2,
                    )
                } shouldBe ConfigResult.Failed(SERVER_YAML, StorageFailure.Failed)
                val journals = mutableListOf<Resource>()
                storage.writes = { resource ->
                    if (resource == state(JOURNAL)) journals += resource
                    FAILED.takeIf { resource == state(JOURNAL) && journals.size == 2 }
                }
                config.update { server ->
                    server.copy(
                        port = 2,
                    )
                } shouldBe ConfigResult.Failed(JOURNAL, StorageFailure.Failed)
                storage.textOf(config(SERVER_YAML)) shouldBe SEED
                storage.textOf(state(JOURNAL)) shouldBe null
            }
        }

        test("leaves its journal when the undo fails, so that the next opening settles it") {
            val storage = seeded().withSeed()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                val journals = mutableListOf<Resource>()
                storage.writes = { resource ->
                    if (resource == state(JOURNAL)) journals += resource
                    val isSecond = journals.size == 2
                    val isMarker = resource == state(JOURNAL) && isSecond
                    val isUndo = resource == config(SERVER_YAML) && isSecond
                    FAILED.takeIf { isMarker || isUndo }
                }
                config.update { server -> server.copy(port = 2) }.shouldBeInstanceOf<ConfigResult.Failed>()
                storage.textOf(state(JOURNAL)).orEmpty() shouldContain "isCommitted: false"
                storage.writes = { null }
            }
            withStore(storage, block = { isWatching = false }) { store ->
                store.valueOf(SERVER).port shouldBe 1
                storage.textOf(state(JOURNAL)) shouldBe null
            }
        }

        test("still succeeds when its snapshot cannot be recorded") {
            val storage = seeded().withSeed()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                storage.writes = { resource -> FAILED.takeIf { resource == state(MANIFEST) } }
                config.update { server -> server.copy(port = 2) }.shouldBeInstanceOf<ConfigResult.Applied>()
                config.backup("label").shouldBeInstanceOf<ConfigResult.Failed>()
                storage.reads = { resource ->
                    onlyWhen(
                        isAffected = resource == state(MANIFEST),
                        result = ResourceRead.Failed(StorageFailure.Failed),
                    )
                }
                config.history().shouldBeEmpty()
            }
        }
    }

    context("the recovery of a journal") {
        test("fails the opening when the journal cannot be read or the state cannot be locked") {
            val storage = seeded().withSeed()
            storage.reads = { resource ->
                onlyWhen(
                    isAffected = resource == state(JOURNAL),
                    result = ResourceRead.Failed(StorageFailure.Unavailable),
                )
            }
            withStore(storage) { store ->
                store.open(SERVER) shouldBe Opening.Unavailable(JOURNAL, StorageFailure.Unavailable)
            }
            storage.reads = { null }
            storage.locks = { resource ->
                onlyWhen(isAffected = resource == state(LOCKED), result = ResourceLocking.Failed(StorageFailure.Locked))
            }
            withStore(storage) { store ->
                store.open(SERVER) shouldBe Opening.Unavailable(LOCKED, StorageFailure.Locked)
            }
        }

        test("sets aside a damaged or an oversized journal") {
            val storage = seeded().withSeed()
            storage.put(state(JOURNAL), "id: [broken")
            withStore(storage) { store -> store.opened(SERVER) }
            storage.textOf(state(JOURNAL)) shouldBe null
            storage.reads = { resource ->
                onlyWhen(
                    isAffected = resource == state(JOURNAL),
                    result = ResourceRead.TooLarge(StoreLimits.MAX_JOURNAL_LENGTH + 1L),
                )
            }
            storage.put(state(JOURNAL), "id: x")
            withStore(storage) { store -> store.opened(SERVER) }
            storage.reads = { null }
            storage.textOf(state(JOURNAL)) shouldBe null
            val names = (storage.list(ResourceArea.State, SERVER_ID) as ResourceListing.Listed).names
            names.count { name -> name.startsWith("journal.corrupt-") } shouldBe 2
        }

        test("never undoes the change of another writer but sets the journal aside as a conflict") {
            val storage = seeded().withSeed()
            val seed = ResourceStamp.of(SEED).value
            val foreign = ResourceStamp.of("other").value
            storage.put(state(JOURNAL), journalOf(entryOf(SERVER_YAML, before = foreign, after = foreign + "x")))
            withStore(storage) { store ->
                store.valueOf(SERVER).port shouldBe 1
            }
            storage.textOf(config(SERVER_YAML)) shouldBe SEED
            val names = (storage.list(ResourceArea.State, SERVER_ID) as ResourceListing.Listed).names
            names.any { name -> name.startsWith("journal.conflict-") } shouldBe true
            storage.put(
                state(JOURNAL),
                journalOf(
                    entryOf(resource = SERVER_YAML, before = foreign, after = seed, blob = "server/blobs/1-missing"),
                ),
            )
            withStore(storage) { store ->
                store.valueOf(SERVER).port shouldBe 1
            }
            storage.put(state(JOURNAL), journalOf(entryOf("not a resource", before = seed, after = seed)))
            withStore(storage) { store -> store.opened(SERVER) }
            storage.textOf(state(JOURNAL)) shouldBe null
        }

        test("undoes a creation by deleting the created text") {
            val storage = seeded().withSeed()
            val seed = ResourceStamp.of(SEED).value
            storage.put(
                state(JOURNAL),
                journalOf(entryOf(SERVER_YAML, before = ResourceStamp.ABSENT.value, after = seed)),
            )
            withStore(storage) { store ->
                store.valueOf(SERVER) shouldBe Server()
            }
            storage.textOf(config(SERVER_YAML)) shouldBe null
        }

        test("completes a committed journal and fails when a resource cannot be read or locked") {
            val storage = seeded().withSeed()
            val seed = ResourceStamp.of(SEED).value
            storage.put(
                state(JOURNAL),
                journalOf(entryOf(SERVER_YAML, before = seed, after = seed), isCommitted = true),
            )
            withStore(storage) { store -> store.opened(SERVER) }
            storage.textOf(state(JOURNAL)) shouldBe null
            storage.put(state(JOURNAL), journalOf(entryOf(SERVER_YAML, before = seed, after = seed)))
            storage.reads = { resource ->
                onlyWhen(
                    isAffected = resource == config(SERVER_YAML),
                    result = ResourceRead.Failed(StorageFailure.Failed),
                )
            }
            withStore(storage) { store -> store.open(SERVER).shouldBeInstanceOf<Opening.Unavailable>() }
            storage.reads = { null }
            storage.locks = { resource ->
                onlyWhen(
                    isAffected = resource == config(SERVER_YAML),
                    result = ResourceLocking.Failed(StorageFailure.Locked),
                )
            }
            withStore(
                storage,
            ) { store -> store.open(SERVER) shouldBe Opening.Unavailable(SERVER_YAML, StorageFailure.Locked) }
            storage.locks = { null }
            storage.deletes = { resource -> FAILED.takeIf { resource == state(JOURNAL) } }
            storage.writes = { resource -> FAILED.takeIf { "journal." in resource.name } }
            storage.put(state(JOURNAL), "id: [broken")
            withStore(
                storage,
            ) { store -> store.open(SERVER) shouldBe Opening.Unavailable(JOURNAL, StorageFailure.Corrupt) }
        }
    }

    context("the history") {
        test("fails a restore whose kept text is gone") {
            val storage = seeded().withSeed()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 2) }
                val snapshot = config.history().single()
                storage.reads = { resource -> ResourceRead.Absent.takeIf { BLOBS in resource.name } }
                config.restore(snapshot).shouldBeInstanceOf<ConfigResult.Failed>()
                storage.reads = { resource -> ResourceRead.TooLarge(1L).takeIf { BLOBS in resource.name } }
                config.restore(snapshot).shouldBeInstanceOf<ConfigResult.Failed>()
                storage.reads = { resource ->
                    onlyWhen(isAffected = BLOBS in resource.name, result = ResourceRead.Failed(StorageFailure.Failed))
                }
                config.restore(snapshot).shouldBeInstanceOf<ConfigResult.Failed>()
                storage.reads = { resource ->
                    onlyWhen(isAffected = BLOBS in resource.name, result = TAMPERED)
                }
                config.restore(snapshot).shouldBeInstanceOf<ConfigResult.Failed>()
                storage.reads = { null }
                storage.writes = { resource -> FAILED.takeIf { resource == state(MANIFEST) } }
                storage.deletes = { resource -> FAILED.takeIf { resource == config(SERVER_YAML) } }
                config.restore(snapshot).shouldBeInstanceOf<ConfigResult.Applied>()
            }
        }

        test("fails a restore of a snapshot it does not know") {
            val storage = seeded().withSeed()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 2) }
                val snapshot = config.history().single()
                storage.put(state(MANIFEST), "snapshots: []\n")
                config.restore(snapshot) shouldBe ConfigResult.Failed(null, StorageFailure.Corrupt)
            }
        }

        test("stays usable when a damaged manifest cannot be set aside") {
            val storage = seeded().withSeed()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                storage.put(state(MANIFEST), "snapshots: [broken")
                storage.writes = { resource -> FAILED.takeIf { "manifest." in resource.name } }
                config.update { server -> server.copy(port = 2) }.shouldBeInstanceOf<ConfigResult.Applied>()
                config.history().shouldBeEmpty()
                storage.writes = { null }
                storage.reads = { resource ->
                    onlyWhen(
                        isAffected = resource == state(MANIFEST),
                        result = ResourceRead.TooLarge(StoreLimits.MAX_MANIFEST_LENGTH + 1L),
                    )
                }
                config.history().shouldBeEmpty()
                storage.listings = { area, _ ->
                    onlyWhen(
                        isAffected = area == ResourceArea.State,
                        result = ResourceListing.Failed(StorageFailure.Failed),
                    )
                }
                storage.reads = { null }
                config.update { server -> server.copy(port = 3) }.shouldBeInstanceOf<ConfigResult.Applied>()
            }
        }
    }

    context("the policies of the definition") {
        test("drop unknown keys and repair invalid values, kept in the history") {
            val dropping = configuration<Server>(SERVER_ID) {
                policies {
                    onUnknown = OnUnknown.Drop
                    onInvalid = OnInvalid.Repair
                }
            }
            val storage = seeded()
            storage.put(config(SERVER_YAML), linesOf("port: many", "colour: red", "host: kept.example"))
            withStore(storage) { store ->
                val config = store.opened(dropping)
                config.value.value shouldBe Server(host = "kept.example")
                config
                    .history()
                    .single()
                    .cause
                    ?.name shouldBe "Repaired"
            }
            val text = storage.textOf(config(SERVER_YAML)).orEmpty()
            text shouldNotContain "colour"
            text shouldNotContain "many"
            text shouldContain "kept.example"
        }

        test("keep the migrated value in memory when the write of the migration fails") {
            val storage = seeded()
            storage.put(config(SERVER_YAML), linesOf("address: old.example"))
            storage.writes = { resource -> FAILED.takeIf { resource == config(SERVER_YAML) } }
            withStore(storage) { store ->
                store.valueOf(SERVER_V2).host shouldBe
                    "old.example"
            }
            storage.textOf(config(SERVER_YAML)).orEmpty() shouldContain "address"
        }
    }

    context("a read-only storage") {
        test("opens without recovery and refuses every write") {
            val storage = seeded().withSeed()
            storage.isForcedReadOnly = true
            withStore(storage) { store ->
                val config = store.opened(SERVER)
                config.isWritable shouldBe false
                config.update { server -> server.copy(port = 2) }.shouldBeInstanceOf<ConfigResult.ReadOnly>()
                config.backup("label").shouldBeInstanceOf<ConfigResult.ReadOnly>()
                config
                    .inspect()
                    .resources
                    .single()
                    .isWritable shouldBe false
            }
        }
    }
})
