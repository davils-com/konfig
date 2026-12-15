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

import com.davils.konfetti.testing.testEventBus
import com.davils.konfig.store.fixture.CrashingStorage
import com.davils.konfig.store.fixture.FakeKeyValueStore
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.Server
import com.davils.konfig.store.fixture.awaited
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.recorderOf
import com.davils.konfig.store.fixture.state
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.memoryStorage
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext

private const val SERVER_YAML: String = "server.yaml"
private const val JOURNAL: String = "server/journal"
private const val MANIFEST: String = "server/manifest"
private const val WRITES: Int = 3
private const val LABEL: String = "keep"

private suspend fun seeded(): ConfigStorage {
    val storage = memoryStorage()
    storage.put(config(SERVER_YAML), linesOf($$"$version: 1", "port: 1"))
    return storage
}

private suspend fun updated(store: ConfigStore) {
    val config = store.opened(SERVER)
    config.update { server -> server.copy(port = 2) }.shouldBeInstanceOf<ConfigResult.Applied>()
}

private suspend fun backedUp(store: ConfigStore) {
    val config = store.opened(SERVER)
    config.backup(LABEL).shouldBeInstanceOf<ConfigResult.Recorded>()
}

private suspend fun journalLength(): Int {
    val recording = CrashingStorage(memoryStorage(), crashAfter = null)
    withStore(recording, block = { isWatching = false }) { store ->
        updated(store)
    }
    return recording.lengthsOf(JOURNAL).max()
}

private suspend fun manifestLengths(): List<Int> {
    val recording = CrashingStorage(seeded(), crashAfter = null)
    withStore(recording, block = { isWatching = false }) { store ->
        val config = store.opened(SERVER)
        repeat(WRITES) { index -> config.update { server -> server.copy(port = index + 2) } }
    }
    return recording.lengthsOf(MANIFEST)
}

private suspend fun backupLength(): Int {
    val recording = CrashingStorage(seeded(), crashAfter = null)
    withStore(recording, block = { isWatching = false }) { store ->
        backedUp(store)
    }
    return recording.lengthsOf(MANIFEST).single()
}

private suspend fun stateNames(storage: ConfigStorage): List<String> =
    when (val listing = storage.list(ResourceArea.State, "server")) {
        is ResourceListing.Listed -> listing.names
        is ResourceListing.Failed -> emptyList()
    }

private suspend fun leftJournal(storage: ConfigStorage): Int {
    val crashing = CrashingStorage(storage, crashAfter = 1)
    shouldThrow<IllegalStateException> {
        withStore(crashing, block = { isWatching = false }) { store ->
            store.opened(SERVER).update { server -> server.copy(port = 2) }
        }
    }.message shouldBe FakeKeyValueStore.CRASH
    crashing.written.map { [name, _] -> name } shouldBe listOf(JOURNAL)
    return crashing.lengthsOf(JOURNAL).single()
}

class StateLimitsTest : FunSpec({
    coroutineTestScope = true

    context("the journal of a write") {
        test("is written at its limit") {
            val length = journalLength()
            withStore(memoryStorage(), block = {
                isWatching = false
                maxJournalLength = length
            }) { store ->
                updated(store)
            }
        }

        test("refuses the whole write one byte past its limit and writes nothing") {
            val length = journalLength()
            val storage = CrashingStorage(memoryStorage(), crashAfter = null)
            withStore(storage, block = {
                isWatching = false
                maxJournalLength = length - 1
            }) { store ->
                val config = store.opened(SERVER)
                val before = storage.mutations
                val refused = config.update { server -> server.copy(port = 2) }
                refused shouldBe ConfigResult.LimitExceeded(
                    resource = JOURNAL,
                    code = StoreViolationCodes.JOURNAL_TOO_LARGE,
                    limit = length - 1L,
                )
                storage.mutations shouldBe before
                config.value.value shouldBe Server()
                config.isDegraded shouldBe false
            }
            storage.textOf(config(SERVER_YAML)) shouldBe null
        }

        test("is read and settled at its limit") {
            val storage = memoryStorage()
            val length = leftJournal(storage)
            withStore(storage, block = {
                isWatching = false
                maxJournalLength = length
            }) { store -> store.opened(SERVER).value.value shouldBe Server() }
            stateNames(storage).none { name -> name.startsWith("journal") } shouldBe true
        }

        test("is set aside one byte past its limit") {
            val storage = memoryStorage()
            val length = leftJournal(storage)
            withStore(storage, block = {
                isWatching = false
                maxJournalLength = length - 1
            }) { store -> store.opened(SERVER).value.value shouldBe Server() }
            storage.textOf(state(JOURNAL)) shouldBe null
            stateNames(storage).single { name -> name.startsWith("journal") } shouldContain "corrupt"
        }
    }

    context("the manifest of a history") {
        test("keeps every snapshot at its limit and drops the oldest ones without a label to fit") {
            val lengths = manifestLengths()
            lengths shouldHaveSize WRITES
            lengths[1] shouldBeGreaterThan lengths[0]
            val storage = seeded()
            withStore(storage, block = {
                isWatching = false
                maxManifestLength = lengths[1]
            }) { store ->
                val config = store.opened(SERVER)
                repeat(WRITES) { index ->
                    config.update { server -> server.copy(port = index + 2) }.shouldBeInstanceOf<ConfigResult.Applied>()
                }
                val history = config.history()
                history shouldHaveSize 2
                config.rollback().shouldBeInstanceOf<ConfigResult.Applied>()
                config.value.value.port shouldBe WRITES
            }
        }

        test("keeps snapshots with a label and refuses a snapshot that does not fit, but not the write") {
            val lengths = manifestLengths()
            val scope = CoroutineScope(currentCoroutineContext() + Job())
            val bus = testEventBus(scope)
            val recorder = recorderOf(bus)
            val storage = seeded()
            withStore(storage, block = {
                isWatching = false
                events = bus
                maxManifestLength = lengths[0]
            }) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 2) }.shouldBeInstanceOf<ConfigResult.Applied>()
                config.backup(LABEL).shouldBeInstanceOf<ConfigResult.Recorded>()
                config.update { server -> server.copy(port = WRITES) }.shouldBeInstanceOf<ConfigResult.Applied>()
                storage.textOf(config(SERVER_YAML)).orEmpty() shouldContain "port: $WRITES"
                config.history().map { snapshot -> snapshot.label } shouldContainExactly listOf(LABEL)
                recorder.awaited { event -> event is ConfigEvent.SnapshotRefused }.toString() shouldBe
                    "SnapshotRefused(server, konfig.store.manifest-too-large)"
            }
            scope.cancel()
        }

        test("records a backup at its limit and refuses one a byte past it, writing nothing") {
            val length = backupLength()
            withStore(seeded(), block = {
                isWatching = false
                maxManifestLength = length
            }) { store -> backedUp(store) }
            val storage = CrashingStorage(seeded(), crashAfter = null)
            withStore(storage, block = {
                isWatching = false
                maxManifestLength = length - 1
            }) { store ->
                val config = store.opened(SERVER)
                val before = storage.mutations
                config.backup(LABEL) shouldBe ConfigResult.LimitExceeded(
                    resource = MANIFEST,
                    code = StoreViolationCodes.MANIFEST_TOO_LARGE,
                    limit = length - 1L,
                )
                storage.mutations shouldBe before
                config.history() shouldBe emptyList()
            }
        }

        test("is read at its limit and set aside one byte past it") {
            val lengths = manifestLengths()
            val storage = seeded()
            withStore(storage, block = { isWatching = false }) { store ->
                store.opened(SERVER).update { server -> server.copy(port = 2) }
            }
            val manifest = storage.textOf(state(MANIFEST)).orEmpty()
            manifest.encodeToByteArray().size shouldBe lengths[0]
            withStore(storage, block = {
                isWatching = false
                maxManifestLength = lengths[0]
            }) { store -> store.opened(SERVER).history() shouldHaveSize 1 }
            withStore(storage, block = {
                isWatching = false
                maxManifestLength = lengths[0] - 1
            }) { store -> store.opened(SERVER).history() shouldBe emptyList() }
            stateNames(storage).single { name -> name.startsWith("manifest") } shouldContain "corrupt"
        }
    }
})
