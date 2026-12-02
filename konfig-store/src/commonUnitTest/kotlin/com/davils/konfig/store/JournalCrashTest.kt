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

import com.davils.katalog.core.memory.memoryProvider
import com.davils.konfig.store.fixture.CrashingStorage
import com.davils.konfig.store.fixture.FakeKeyValueStore
import com.davils.konfig.store.fixture.ROOT
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.STATE
import com.davils.konfig.store.fixture.Server
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.state
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.withFiles
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.fileStorage
import com.davils.konfig.store.storage.keyValueStorage
import com.davils.konfig.store.storage.memoryStorage
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeIn
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

private const val SERVER_YAML: String = "server.yaml"
private const val BASE_YAML: String = "base.yaml"
private const val OLD_HOST: String = "old.example"
private const val NEW_HOST: String = "new.example"
private const val NEW_PORT: Int = 2

private val OLD: Server = Server(host = OLD_HOST, port = 1)
private val NEW: Server = Server(host = NEW_HOST, port = NEW_PORT)
private val JOURNAL = state("server/journal")

private suspend fun seeded(storage: ConfigStorage) {
    storage.put(config(SERVER_YAML), linesOf($$"$include:", "  - $BASE_YAML", "host: $OLD_HOST"))
    storage.put(config(BASE_YAML), linesOf("port: 1"))
}

private suspend fun written(storage: ConfigStorage) {
    withStore(storage, block = { isWatching = false }) { store ->
        val config = store.opened(SERVER)
        config.value.value shouldBe OLD
        config.update { NEW }.shouldBeInstanceOf<ConfigResult.Applied>()
    }
}

private suspend fun crashed(storage: ConfigStorage) {
    shouldThrow<IllegalStateException> { written(storage) }.message shouldBe FakeKeyValueStore.CRASH
}

private suspend fun recovered(storage: ConfigStorage): Server {
    var value = OLD
    withStore(storage, block = { isWatching = false }) { store ->
        val config = store.opened(SERVER)
        value = config.value.value
        value shouldBeIn listOf(OLD, NEW)
        storage.textOf(JOURNAL) shouldBe null
        config.update { server -> server.copy(port = NEW_PORT + 1) }.shouldBeInstanceOf<ConfigResult.Applied>()
    }
    return value
}

private suspend fun everyStep(using: suspend (suspend (ConfigStorage) -> Unit) -> Unit) {
    var steps = 0
    using { storage ->
        seeded(storage)
        val counting = CrashingStorage(storage, crashAfter = null)
        written(counting)
        steps = counting.mutations
        storage.textOf(config(BASE_YAML)).orEmpty() shouldContain "port: $NEW_PORT"
        storage.textOf(config(SERVER_YAML)).orEmpty() shouldContain NEW_HOST
    }
    val outcomes = mutableSetOf<Server>()
    repeat(steps) { step ->
        using { storage ->
            seeded(storage)
            crashed(CrashingStorage(storage, crashAfter = step))
            outcomes += recovered(storage)
        }
    }
    outcomes shouldBe setOf(OLD, NEW)
}

class JournalCrashTest : FunSpec({
    coroutineTestScope = true

    context("a crash after every step of a write of two resources") {
        test("leaves the old or the new texts in memory") {
            everyStep { body -> body(memoryStorage()) }
        }

        test("leaves the old or the new texts on a file system in memory") {
            everyStep { body ->
                withFiles(
                    memoryProvider(),
                ) { files -> body(fileStorage(files, root = ROOT, state = STATE)) }
            }
        }

        test("leaves the old or the new texts in a key-value store") {
            everyStep { body -> body(keyValueStorage(FakeKeyValueStore())) }
        }

        test("leaves the old or the new texts when the key-value store fails between two keys") {
            val counting = FakeKeyValueStore()
            seeded(keyValueStorage(counting))
            val before = counting.mutations
            written(keyValueStorage(counting))
            val steps = counting.mutations - before
            val outcomes = mutableSetOf<Server>()
            repeat(steps) { step ->
                val values = FakeKeyValueStore()
                seeded(keyValueStorage(values))
                values.crashAfter = values.mutations + step
                crashed(keyValueStorage(values))
                values.crashAfter = null
                outcomes += recovered(keyValueStorage(values))
            }
            outcomes shouldBe setOf(OLD, NEW)
        }
    }
})
