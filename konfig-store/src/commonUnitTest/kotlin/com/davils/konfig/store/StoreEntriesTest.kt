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

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.file.getOrThrow
import com.davils.katalog.core.fileSystem
import com.davils.katalog.core.memory.memory
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.Scheme
import com.davils.katalog.core.readText
import com.davils.konfig.store.fixture.ROOT
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.STATE
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.withFiles
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.store.storage.memoryStorage
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.testing.TestClock
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

private const val PORT: Int = 9090
private const val DEFAULT_PORT: Int = 8080
private const val SERVER_YAML: String = "server.yaml"
private const val BROKEN_TEXT: String = "port: [unclosed"

private suspend fun withStorageDirectories(test: suspend (FileSystem) -> Unit) {
    val scope = CoroutineScope(currentCoroutineContext() + Job())
    val files = fileSystem(scope) {
        mount(Scheme.of("config")) { memory() }
        mount(Scheme.of("state")) { memory() }
    }
    try {
        test(files)
    } finally {
        withContext(NonCancellable) { files.close() }
        scope.cancel()
    }
}

private suspend fun withConfigStore(block: ConfigStoreBuilder.() -> Unit, test: suspend (ConfigStore) -> Unit) {
    val scope = CoroutineScope(currentCoroutineContext() + Job())
    val store = configStore(scope) {
        clock = TestClock()
        block()
    }
    try {
        test(store)
    } finally {
        withContext(NonCancellable) { store.close() }
        scope.cancel()
    }
}

class StoreEntriesTest : FunSpec({
    coroutineTestScope = true

    context("a store in files") {
        test("keeps its texts in config and its records in state of konfig by default") {
            withStorageDirectories { files ->
                withConfigStore(block = { inFiles(files) }) { store ->
                    val server = store.openOrThrow(SERVER)
                    server.update { current -> current.copy(port = PORT) }

                    files.readText(Path.parse("config://$SERVER_YAML")).getOrThrow() shouldContain "port: $PORT"
                    store.configuration.storage.kind shouldBe "files"
                }
            }
        }

        test("keeps its texts and its records where the application says") {
            withFiles { files ->
                withConfigStore(block = { inFiles(files, root = ROOT, state = STATE) }) { store ->
                    store.openOrThrow(SERVER).update { current -> current.copy(port = PORT) }

                    files.readText(ROOT.child(SERVER_YAML)).getOrThrow() shouldContain "port: $PORT"
                }
            }
        }
    }

    context("a store in the local storage of the browser") {
        test("keeps one key per value in Web Storage") {
            withConfigStore(block = { inLocalStorage(prefix = "inventory:") }) { store ->
                store.configuration.storage.kind shouldBe "web-storage"
            }
        }

        test("refuses a prefix Web Storage refuses") {
            shouldThrow<ValidationException> {
                withConfigStore(block = { inLocalStorage(prefix = "bad prefix") }) {}
            }
        }
    }

    context("opening or throwing") {
        test("returns the configuration it opened") {
            withStore(memoryStorage()) { store ->
                val server = store.openOrThrow(SERVER)
                val value = server.value.value
                value.port shouldBe DEFAULT_PORT
            }
        }

        test("throws with the result of the open and without the text") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf(BROKEN_TEXT))
            withStore(storage) { store ->
                val thrown = shouldThrow<ConfigOpenException> { store.openOrThrow(SERVER) }

                thrown.id shouldBe "server"
                thrown.message shouldContain "\"server\""
                thrown.message shouldNotContain BROKEN_TEXT
                thrown.opening.shouldBeInstanceOf<Opening.Corrupt>()
            }
        }

        test("names the kind of every result that is no configuration") {
            ConfigOpenException("a", Opening.Invalid(emptyList())).message shouldContain "invalid"
            ConfigOpenException("a", Opening.Corrupt(SERVER_YAML, emptyList())).message shouldContain "corrupt"
            ConfigOpenException("a", Opening.TooNew(SERVER_YAML, stored = 2, supported = 1)).message shouldContain
                "too new"
            ConfigOpenException("a", Opening.Unavailable(null, StorageFailure.Unavailable)).message shouldContain
                "unavailable"
        }
    }
})
