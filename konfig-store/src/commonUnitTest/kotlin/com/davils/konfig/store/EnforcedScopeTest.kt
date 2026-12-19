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
import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.fileSystem
import com.davils.katalog.core.memory.memory
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.Scheme
import com.davils.katalog.core.writeText
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.inRealTime
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.ResourceChange
import com.davils.konfig.store.storage.fileStorage
import com.davils.konfig.store.storage.memoryStorage
import com.davils.kore.core.validation.report.ValidationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds

private const val USER_TEXT: String = "server.yaml"

private const val POLICY_NAME: String = "policy/server.yaml"

private const val SHARED_NAME: String = "policy://server.yaml"

private const val ENFORCED: String = "policy"

private const val HOST_LINE: String = "host: $ENFORCED"

private const val PORT: Int = 7

private const val BROKEN: String = "host: [\n"

private val POLICY: ConfigScope = ConfigScope(ENFORCED)

private val HOST: JsonPointer = JsonPointer.of("host")

private val enforced: OpeningBuilder.(String) -> Unit = { resource ->
    scope(POLICY, resource) { isEnforced = true }
    scope(ConfigScope.User, USER_TEXT)
}

private suspend fun ConfigStore.enforcedServer(resource: String = POLICY_NAME, block: OpeningBuilder.() -> Unit = {}) =
    open(SERVER) {
        enforced(resource)
        block()
    }

private suspend fun withMounts(test: suspend (FileSystem) -> Unit) {
    val scope = CoroutineScope(currentCoroutineContext() + Job())
    val files = fileSystem(scope) {
        listOf("config", "state", ENFORCED).forEach { name -> mount(Scheme.of(name)) { memory() } }
    }
    try {
        test(files)
    } finally {
        withContext(NonCancellable) { files.close() }
        scope.cancel()
    }
}

class EnforcedScopeTest : FunSpec({
    coroutineTestScope = true

    context("an enforced scope") {
        test("wins over the scopes after it, the environment and the overrides, and cannot be changed") {
            val storage = memoryStorage()
            storage.put(config(POLICY_NAME), linesOf(HOST_LINE))
            storage.put(config(USER_TEXT), linesOf("host: user", "port: $PORT"))
            withStore(storage) { store ->
                val server = store.enforcedServer { override(HOST, "override") }.opened()
                server.value.value.host shouldBe ENFORCED
                server.value.value.port shouldBe PORT
                server.isEnforced(HOST) shouldBe true
                server.isEnforced(JsonPointer.of("port")) shouldBe false
                val refused = server.update { value -> value.copy(host = "mine") }
                val diagnostics = refused.shouldBeInstanceOf<ConfigResult.Rejected>().diagnostics
                diagnostics.single(ConfigDiagnostic::isError).code shouldBe ConfigurationViolationCodes.ENFORCED
                server.update { value -> value.copy(port = PORT + 1) }.shouldBeInstanceOf<ConfigResult.Applied>()
                server.reset(HOST).shouldBeInstanceOf<ConfigResult.Rejected>()
                storage.textOf(config(POLICY_NAME)) shouldBe linesOf(HOST_LINE)
                storage.textOf(config(USER_TEXT)).orEmpty() shouldContain "port: ${PORT + 1}"
            }
        }

        test("applies its profiles as well") {
            val storage = memoryStorage()
            storage.put(config(POLICY_NAME), linesOf(HOST_LINE))
            storage.put(config("policy/server.strict.yaml"), linesOf("host: strict"))
            withStore(storage) { store ->
                val server = store.enforcedServer { profiles("strict") }.opened()
                server.value.value.host shouldBe "strict"
            }
        }

        test("is never repaired, moved aside or written to, so a broken one fails the opening") {
            val repairs = listOf(OnCorrupt.Fail, OnCorrupt.Reset, OnCorrupt.Restore, OnCorrupt.Quarantine)
            repairs.forEach { repair ->
                val storage = memoryStorage()
                storage.put(config(POLICY_NAME), BROKEN)
                withStore(storage) { store ->
                    store.enforcedServer { onCorrupt = repair }.shouldBeInstanceOf<Opening.Corrupt>()
                }
                storage.textOf(config(POLICY_NAME)) shouldBe BROKEN
            }
        }

        test("is read-only, so it cannot be the scope that is written to") {
            shouldThrow<ValidationException> {
                withStore(memoryStorage()) { store -> store.enforcedServer { writeTo = POLICY } }
            }
        }
    }

    context("a read-only scope") {
        test("is not moved aside either when it is broken") {
            val storage: ConfigStorage = memoryStorage()
            storage.put(config(POLICY_NAME), BROKEN)
            withStore(storage) { store ->
                val opening = store.open(SERVER) {
                    scope(ConfigScope.System, POLICY_NAME) { isReadOnly = true }
                    scope(ConfigScope.User, USER_TEXT)
                    onCorrupt = OnCorrupt.Quarantine
                }
                opening.shouldBeInstanceOf<Opening.Corrupt>()
            }
            storage.textOf(config(POLICY_NAME)) shouldBe BROKEN
        }
    }

    context("a shared directory") {
        test("that is missing is tried again, and whoever watches reads again then") {
            withMounts { files ->
                val storage = fileStorage(
                    fileSystem = files,
                    root = Path.parse("config://"),
                    state = Path.parse("state://konfig"),
                    shared = listOf(Path.parse("system://")),
                )
                storage.watch().first() shouldBe ResourceChange.Resynchronized
            }
        }

        test("is followed while the configuration is open") {
            inRealTime {
                withMounts { files ->
                    val scope = CoroutineScope(currentCoroutineContext() + Job())
                    val store = configStore(scope) { inFiles(files, shared = listOf(Path.parse("policy://"))) }
                    val server = store.enforcedServer(SHARED_NAME).opened()
                    server.value.value.host shouldBe "localhost"
                    files.writeText(Path.parse(SHARED_NAME), linesOf(HOST_LINE))
                    withTimeout(10.seconds) { server.value.first { value -> value.host == ENFORCED } }
                    server.isEnforced(HOST) shouldBe true
                    files.writeText(Path.parse(SHARED_NAME), BROKEN)
                    withTimeout(10.seconds) { while (!server.isDegraded) server.reload() }
                    server.value.value.host shouldBe ENFORCED
                    store.close()
                    scope.cancel()
                }
            }
        }
    }
})
