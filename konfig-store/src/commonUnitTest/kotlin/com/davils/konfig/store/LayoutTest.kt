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
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.configuration
import com.davils.konfig.core.layer.LayerRole
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.fixture.EDITOR
import com.davils.konfig.store.fixture.Editor
import com.davils.konfig.store.fixture.MEMORY
import com.davils.konfig.store.fixture.ROOT
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.STATE
import com.davils.konfig.store.fixture.Server
import com.davils.konfig.store.fixture.WINDOW
import com.davils.konfig.store.fixture.Window
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.valueOf
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.fileStorage
import com.davils.konfig.store.storage.memoryStorage
import com.davils.kore.core.validation.violation.ViolationCode
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext

private const val PORT_LINE: String = "port: 1"

private const val SERVER_YAML: String = "server.yaml"
private const val BASE_YAML: String = "base.yaml"
private const val INCLUDE_BASE: String = "  - $BASE_YAML"
private const val UI_YAML: String = "ui.yaml"
private const val HOST_LINE: String = "host: root.example"
private const val INCLUDE: String = $$"$include:"
private const val WIDE: Int = 1_024
private const val LARGE: Int = 14
private const val PORT: Int = 3
private const val CONNECTIONS: Int = 5
private const val SHARED_PORT: Int = 7

private suspend fun ConfigStorage.seeded(vararg texts: Pair<String, String>) {
    texts.forEach { (name, text) -> put(config(name), text) }
}

private suspend fun codesOf(
    storage: ConfigStorage,
    definition: ConfigDefinition<Server> = SERVER,
): List<ViolationCode> {
    var codes = emptyList<ViolationCode>()
    withStore(storage) { store ->
        val invalid = store.open(definition).shouldBeInstanceOf<Opening.Invalid>()
        codes = invalid.diagnostics.map { found -> found.code }
    }
    return codes
}

class LayoutTest : FunSpec({
    coroutineTestScope = true

    context("includes") {
        test("merge the included resources beneath the including one, at their place") {
            val storage = memoryStorage()
            storage.seeded(
                SERVER_YAML to linesOf(
                    INCLUDE,
                    INCLUDE_BASE,
                    "  - path: limits.yaml",
                    "    at: /limits",
                    HOST_LINE,
                ),
                BASE_YAML to linesOf("port: $PORT", "host: base.example"),
                "limits.yaml" to linesOf("connections: $CONNECTIONS"),
            )
            withStore(storage) { store ->
                val config = store.opened(SERVER)
                config.value.value.host shouldBe "root.example"
                config.value.value.port shouldBe PORT
                config.value.value.limits.connections shouldBe CONNECTIONS
                config.inspect().resources.map { resource -> resource.role } shouldContainExactly
                    listOf(LayerRole.Include, LayerRole.Include, LayerRole.Root)
                config.update { server -> server.copy(port = PORT + 1) }.shouldBeInstanceOf<ConfigResult.Applied>()
                storage.textOf(config(BASE_YAML)).orEmpty() shouldContain "port: ${PORT + 1}"
            }
        }

        test("expand a glob in the order of the names") {
            val storage = memoryStorage()
            storage.seeded(
                SERVER_YAML to linesOf(INCLUDE, "  - conf.d/*.yaml"),
                "conf.d/a.yaml" to linesOf(PORT_LINE),
                "conf.d/b.yaml" to linesOf("port: 2"),
                "conf.d/c.txt" to linesOf("port: 9"),
            )
            withStore(storage) { store ->
                store.valueOf(SERVER).port shouldBe 2
            }
        }

        test("may be optional but must exist otherwise") {
            val storage = memoryStorage()
            storage.seeded(SERVER_YAML to linesOf(INCLUDE, "  - path: missing.yaml", "    optional: true"))
            withStore(storage) { store ->
                store.valueOf(SERVER) shouldBe Server()
            }
            storage.seeded(SERVER_YAML to linesOf(INCLUDE, "  - missing.yaml"))
            codesOf(storage) shouldContain StoreViolationCodes.INCLUDE_MISSING
        }

        test("refuse a cycle") {
            val storage = memoryStorage()
            storage.seeded(
                SERVER_YAML to linesOf(INCLUDE, INCLUDE_BASE),
                BASE_YAML to linesOf(INCLUDE, "  - $SERVER_YAML"),
            )
            codesOf(storage) shouldContain StoreViolationCodes.INCLUDE_CYCLE
        }

        test("nest as deep as the definition allows and not deeper") {
            val shallow = configuration<Server>("server") { limits { maxIncludeDepth = 1 } }
            val storage = memoryStorage()
            storage.seeded(SERVER_YAML to linesOf(INCLUDE, INCLUDE_BASE), BASE_YAML to linesOf(PORT_LINE))
            withStore(storage) { store ->
                store.valueOf(shallow).port shouldBe 1
            }
            storage.seeded(BASE_YAML to linesOf(INCLUDE, "  - deep.yaml"), "deep.yaml" to linesOf("port: 2"))
            codesOf(storage, shallow) shouldContain StoreViolationCodes.INCLUDE_LIMIT
        }

        test("span as many resources as the definition allows and not more") {
            val small = configuration<Server>("server") { limits { maxFiles = 2 } }
            val storage = memoryStorage()
            storage.seeded(SERVER_YAML to linesOf(INCLUDE, INCLUDE_BASE), BASE_YAML to linesOf(PORT_LINE))
            withStore(storage) { store ->
                store.valueOf(small).port shouldBe 1
            }
            storage.seeded(SERVER_YAML to linesOf(INCLUDE, INCLUDE_BASE, "  - more.yaml"), "more.yaml" to "{}\n")
            codesOf(storage, small) shouldContain StoreViolationCodes.INCLUDE_LIMIT
        }

        test("never leave the storage and reach other schemes only when allowed") {
            val storage = memoryStorage()
            listOf(
                "../outside.yaml",
                "system://shared.yaml",
                "system://shared/*.yaml",
                "[broken.yaml",
            ).forEach { target ->
                storage.seeded(SERVER_YAML to linesOf(INCLUDE, "  - \"$target\""))
                codesOf(storage) shouldContain StoreViolationCodes.INCLUDE_DENIED
            }
        }

        test("read an allowed scheme through the file system") {
            val scope = CoroutineScope(currentCoroutineContext() + Job())
            val shared = memoryProvider()
            shared.put(path = "shared.yaml", text = linesOf("port: $SHARED_PORT"))
            val files = fileSystem(scope) {
                mount(MEMORY) { memory() }
                mount(Scheme.of("system")) { memory(shared) }
            }
            val storage = fileStorage(files, root = ROOT, state = STATE)
            storage.seeded(SERVER_YAML to linesOf(INCLUDE, "  - system://shared.yaml"))
            withStore(storage) { store ->
                val config = store.opened(SERVER) { allowInclude("system") }
                config.value.value.port shouldBe SHARED_PORT
                config
                    .inspect()
                    .resources
                    .first()
                    .isWritable shouldBe false
            }
            files.close()
            scope.cancel()
        }
    }

    context("several configurations in one resource") {
        test("read and write only their own part and keep the rest") {
            val storage = memoryStorage()
            storage.seeded(
                UI_YAML to linesOf("# the interface", "window:", "  width: 100 # wide", "editor:", "  font: serif"),
            )
            withStore(storage) { store ->
                val window = store.opened(WINDOW) { scope(ConfigScope.User, UI_YAML) { at = WINDOW_AT } }
                val editor = store.opened(EDITOR) { scope(ConfigScope.User, UI_YAML) { at = EDITOR_AT } }
                window.value.value shouldBe Window(width = 100)
                editor.value.value shouldBe Editor(font = "serif")
                window.update { value -> value.copy(width = WIDE) }.shouldBeInstanceOf<ConfigResult.Applied>()
                editor.update { value -> value.copy(size = LARGE) }.shouldBeInstanceOf<ConfigResult.Applied>()
                val text = storage.textOf(config(UI_YAML)).orEmpty()
                text shouldContain "# the interface"
                text shouldContain "width: $WIDE # wide"
                text shouldContain "font: serif"
                text shouldContain "size: $LARGE"
                window.reload()
                window.value.value shouldBe Window(width = WIDE)
                window
                    .inspect()
                    .resources
                    .single()
                    .at shouldBe WINDOW_AT
            }
        }

        test("create their part in a resource that holds another one") {
            val storage = memoryStorage()
            storage.seeded(UI_YAML to linesOf("editor:", "  font: serif"))
            withStore(storage) { store ->
                val window = store.opened(WINDOW) { scope(ConfigScope.User, UI_YAML) { at = WINDOW_AT } }
                window.value.value shouldBe Window()
                window.update { value -> value.copy(height = 1) }.shouldBeInstanceOf<ConfigResult.Applied>()
                val text = storage.textOf(config(UI_YAML)).orEmpty()
                text shouldContain "font: serif"
                text shouldContain "height: 1"
            }
        }
    }
})

private val WINDOW_AT = JsonPointer
    .of("window")
private val EDITOR_AT = JsonPointer
    .of("editor")
