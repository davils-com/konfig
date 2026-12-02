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
import com.davils.knot.environment.environment
import com.davils.konfig.core.change.ConfigChangeCause
import com.davils.konfig.core.configuration
import com.davils.konfig.core.layer.LayerRole
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.SERVER_V2
import com.davils.konfig.store.fixture.Server
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.firstOf
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.memoryStorage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.yield
import kotlin.time.Duration.Companion.seconds

private const val PORT_LINE: String = "port: 1"
private const val HOST_A_LINE: String = "host: a.example"

private const val SERVER_YAML: String = "server.yaml"
private const val SYSTEM_YAML: String = "system/server.yaml"
private const val USER_YAML: String = "user/server.yaml"
private const val OTHER_HOST: String = "example.org"
private const val HIGH_PORT: Int = 9090
private const val OTHER_PORT: Int = 7070
private const val MORE_THREADS: Int = 16
private const val PROFILE_PORT: Int = 3
private const val NEWER_PORT: Int = 4
private const val ENVIRONMENT_PORT: Int = 5

private val PORT: JsonPointer = JsonPointer.of("port")
private val HOST: JsonPointer = JsonPointer.of("host")

class ConfigTest : FunSpec({
    coroutineTestScope = true

    context("opening") {
        test("gives the defaults without any resource and keeps the missing scope resource writable") {
            withStore(memoryStorage()) { store ->
                val config = store.opened(SERVER)
                config.value.value shouldBe Server()
                config.isWritable shouldBe true
                val inspection = config.inspect()
                inspection.resources.map { resource -> resource.name } shouldContainExactly listOf(SERVER_YAML)
                inspection.resources.single().isPresent shouldBe false
                inspection.resources.single().role shouldBe LayerRole.Root
                config.originOf(PORT) shouldBe ConfigOrigin.Default
            }
        }

        test("reads the scopes in their order so that a later one wins") {
            val storage = memoryStorage()
            storage.put(config(SYSTEM_YAML), linesOf("host: system.example", PORT_LINE))
            storage.put(config(USER_YAML), linesOf("port: 2"))
            withStore(storage) { store ->
                val config = store.opened(SERVER) {
                    scope(ConfigScope.System, SYSTEM_YAML) { isReadOnly = true }
                    scope(ConfigScope.User, USER_YAML)
                }
                config.value.value.host shouldBe "system.example"
                config.value.value.port shouldBe 2
                val origin = config.originOf(PORT).shouldBeInstanceOf<ConfigOrigin.Document>()
                origin.scope shouldBe ConfigScope.User
            }
        }

        test("reads the profiles next to the resource of a scope") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf(PORT_LINE))
            storage.put(config("server.local.yaml"), linesOf("port: $PROFILE_PORT"))
            withStore(storage) { store ->
                val config = store.opened(SERVER) { profiles("local", "missing") }
                config.value.value.port shouldBe PROFILE_PORT
                config.inspect().resources.map { resource -> resource.profile } shouldContainExactly listOf(
                    null,
                    "local",
                )
            }
        }

        test("applies the environment and overrides above every text") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf(PORT_LINE, "host: file.example"))
            withStore(
                storage,
                block = { environment = environment { variable(name = "APP_PORT", value = "$ENVIRONMENT_PORT") } },
            ) { store ->
                val config = store.opened(SERVER) {
                    environmentPrefix = "APP"
                    override(HOST, OTHER_HOST)
                }
                config.value.value.port shouldBe ENVIRONMENT_PORT
                config.value.value.host shouldBe OTHER_HOST
                config.originOf(HOST) shouldBe ConfigOrigin.Override
            }
        }

        test("refuses a configuration that does not decode") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf("port: many"))
            withStore(storage) { store ->
                val opening = store.open(SERVER).shouldBeInstanceOf<Opening.Invalid>()
                opening.diagnostics.shouldNotBeEmptyList()
                opening.toString() shouldContain "Invalid"
            }
        }

        test("migrates an older text and writes it back with its version") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf("# the server", "address: old.example"))
            withStore(storage) { store ->
                val config = store.opened(SERVER_V2)
                config.value.value.host shouldBe "old.example"
                val text = storage.textOf(config(SERVER_YAML)).orEmpty()
                text shouldContain $$"$version: 2"
                text shouldContain "host: old.example"
                text shouldContain "# the server"
                config.history().single().cause shouldBe ConfigChangeCause.Migrated
            }
        }

        test("refuses a newer text by default and opens it read-only on request") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf($$"$version: 2", "port: $NEWER_PORT"))
            withStore(storage) { store ->
                val tooNew = store.open(SERVER).shouldBeInstanceOf<Opening.TooNew>()
                tooNew.stored shouldBe 2
                tooNew.supported shouldBe 1
                tooNew.resource shouldBe SERVER_YAML
                val config = store.opened(SERVER) { onNewer = OnNewer.ReadOnly }
                config.value.value.port shouldBe NEWER_PORT
                config.isWritable shouldBe false
                config.update { server -> server.copy(port = 1) }.shouldBeInstanceOf<ConfigResult.ReadOnly>()
                config
                    .inspect()
                    .resources
                    .single()
                    .isNewer shouldBe true
            }
        }
    }

    context("updating") {
        test("writes the minimal change, keeps the comments and reports the change") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf("# where it listens", "port: 1 # the port", HOST_A_LINE))
            withStore(storage) { store ->
                val config = store.opened(SERVER)
                coroutineScope {
                    val updates = async { config.changes.first() }
                    yield()
                    val result = config.update { server -> server.copy(port = HIGH_PORT) }
                    result.shouldBeInstanceOf<ConfigResult.Applied>().changes.map { change -> change.pointer } shouldBe
                        listOf(PORT)
                    val update = updates.await().shouldBeInstanceOf<ConfigUpdate.Changed>()
                    update.changes.single().cause shouldBe ConfigChangeCause.Updated
                }
                config.value.value.port shouldBe HIGH_PORT
                val text = storage.textOf(config(SERVER_YAML)).orEmpty()
                text shouldContain "# where it listens"
                text shouldContain "port: $HIGH_PORT # the port"
                text shouldContain HOST_A_LINE
            }
        }

        test("leaves an unchanged value alone") {
            withStore(memoryStorage()) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server } shouldBe ConfigResult.Unchanged
            }
        }

        test("refuses a value the validation of the definition rejects") {
            val strict = configuration<Server>("server") {
                validation { server -> if (server.port < 1) fail("must be positive") }
            }
            withStore(memoryStorage()) { store ->
                val config = store.opened(strict)
                config.update { server -> server.copy(port = 0) }.shouldBeInstanceOf<ConfigResult.Rejected>()
                config.value.value.port shouldBe Server().port
            }
        }

        test("refuses to write to a read-only scope") {
            withStore(memoryStorage()) { store ->
                val config = store.opened(SERVER) {
                    scope(ConfigScope.System, SYSTEM_YAML) { isReadOnly = true }
                    scope(ConfigScope.User, USER_YAML)
                }
                val result = config.update(ConfigScope.System) { server -> server.copy(port = 1) }
                result.shouldBeInstanceOf<ConfigResult.ReadOnly>().reason shouldContain "scope"
            }
        }

        test("resets a value so that the default applies again") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf(PORT_LINE, HOST_A_LINE))
            withStore(storage) { store ->
                val config = store.opened(SERVER)
                config.reset(PORT).shouldBeInstanceOf<ConfigResult.Applied>()
                config.value.value.port shouldBe Server().port
                storage.textOf(config(SERVER_YAML)).orEmpty() shouldNotContain "port"
            }
        }

        test("selects a part of the value") {
            withStore(memoryStorage()) { store ->
                val config = store.opened(SERVER)
                coroutineScope {
                    val ports = async { config.select(Server::port).firstOf(2) }
                    yield()
                    config.update { server -> server.copy(host = OTHER_HOST) }
                    config.update { server -> server.copy(port = OTHER_PORT) }
                    ports.await() shouldBe listOf(Server().port, OTHER_PORT)
                }
            }
        }

        test("holds a value that needs a restart") {
            withStore(memoryStorage()) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(threads = MORE_THREADS) }
                config.value.value.threads shouldBe Server().threads
                config.pendingRestart.value shouldBe listOf(JsonPointer.of("threads"))
                config.inspect().pendingRestart shouldBe listOf(JsonPointer.of("threads"))
            }
        }

        test("retries once over a change of another writer and keeps it") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf(PORT_LINE))
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                storage.put(config(SERVER_YAML), linesOf(PORT_LINE, "host: other.example"))
                config.update { server -> server.copy(port = HIGH_PORT) }.shouldBeInstanceOf<ConfigResult.Applied>()
                config.value.value shouldBe Server(port = HIGH_PORT, host = "other.example")
            }
        }

        test("answers closed once it is closed, and closing again does nothing") {
            withStore(memoryStorage()) { store ->
                val config = store.opened(SERVER)
                config.close()
                config.close()
                config.isClosed shouldBe true
                config.update { server -> server.copy(port = 1) } shouldBe ConfigResult.Closed
                config.reload() shouldBe ConfigResult.Closed
                store.configs.shouldBeEmpty()
                config.toString() shouldContain "isClosed=true"
            }
        }
    }

    context("reloading") {
        test("reads what another writer changed") {
            val storage = memoryStorage()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                storage.put(config(SERVER_YAML), linesOf("port: $PROFILE_PORT"))
                config.reload().shouldBeInstanceOf<ConfigResult.Applied>()
                config.value.value.port shouldBe PROFILE_PORT
                config.reload() shouldBe ConfigResult.Unchanged
            }
        }

        test("follows the storage and ignores its own writes") {
            val storage = memoryStorage()
            withStore(storage) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = HIGH_PORT) }
                delay(1.seconds)
                storage.put(config(SERVER_YAML), linesOf("port: $OTHER_PORT"))
                delay(1.seconds)
                config.value.value.port shouldBe OTHER_PORT
            }
        }

        test("keeps the last good value when a reload fails and recovers afterwards") {
            val storage = memoryStorage()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER)
                storage.put(config(SERVER_YAML), linesOf("port: [broken"))
                config.reload().shouldBeInstanceOf<ConfigResult.Rejected>()
                config.isDegraded shouldBe true
                config.value.value shouldBe Server()
                store.check().status.name shouldBe "Degraded"
                storage.put(config(SERVER_YAML), linesOf("port: 2"))
                config.reload().shouldBeInstanceOf<ConfigResult.Applied>()
                config.isDegraded shouldBe false
                store.check().status.name shouldBe "Up"
            }
        }
    }
})

private fun <T> List<T>.shouldNotBeEmptyList() {
    isEmpty() shouldBe false
}
