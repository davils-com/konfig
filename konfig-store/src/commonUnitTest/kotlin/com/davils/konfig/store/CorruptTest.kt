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
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.Server
import com.davils.konfig.store.fixture.WINDOW
import com.davils.konfig.store.fixture.Window
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.memoryStorage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf

private const val SERVER_YAML: String = "server.yaml"
private const val UI_YAML: String = "ui.yaml"
private const val BROKEN: String = "port: [unclosed\n"
private const val QUARANTINE_START: String = "server.corrupt-"

private suspend fun ConfigStorage.names(): List<String> = (
    list(
        ResourceArea.Config,
        "",
    ) as ResourceListing.Listed
    ).names

class CorruptTest : FunSpec({
    coroutineTestScope = true

    context("a corrupt resource") {
        test("fails the opening by default and keeps the resource") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), BROKEN)
            withStore(storage) { store ->
                val corrupt = store.open(SERVER).shouldBeInstanceOf<Opening.Corrupt>()
                corrupt.resource shouldBe SERVER_YAML
                corrupt.diagnostics.isNotEmpty() shouldBe true
                corrupt.toString() shouldContain SERVER_YAML
            }
            storage.textOf(config(SERVER_YAML)) shouldBe BROKEN
        }

        test("is replaced by the template on reset and kept in the history") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), BROKEN)
            withStore(storage) { store ->
                val config = store.opened(SERVER) { onCorrupt = OnCorrupt.Reset }
                config.value.value shouldBe Server()
                config.history().single().cause shouldBe ConfigChangeCause.Reset
            }
        }

        test("is replaced by its last good text on restore") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), linesOf("port: 1"))
            withStore(storage) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 2) }
            }
            storage.put(config(SERVER_YAML), BROKEN)
            withStore(storage) { store ->
                val config = store.opened(SERVER) { onCorrupt = OnCorrupt.Restore }
                config.value.value.port shouldBe 1
            }
        }

        test("fails on restore without a good text in the history") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), BROKEN)
            withStore(storage) { store ->
                store.open(SERVER) { onCorrupt = OnCorrupt.Restore }.shouldBeInstanceOf<Opening.Corrupt>()
            }
        }

        test("is moved aside on quarantine and the configuration continues without it") {
            val storage = memoryStorage()
            storage.put(config(SERVER_YAML), BROKEN)
            withStore(storage) { store ->
                val config = store.opened(SERVER) { onCorrupt = OnCorrupt.Quarantine }
                config.value.value shouldBe Server()
            }
            val names = storage.names()
            names.size shouldBe 1
            names.single().startsWith(QUARANTINE_START) shouldBe true
            storage.textOf(config(names.single())) shouldBe BROKEN
        }

        test("is handled by the policy on a reload too") {
            val storage = memoryStorage()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(SERVER) { onCorrupt = OnCorrupt.Quarantine }
                config.update { server -> server.copy(port = 2) }
                storage.put(config(SERVER_YAML), BROKEN)
                config.reload().shouldBeInstanceOf<ConfigResult.Applied>()
                config.value.value shouldBe Server()
                config.isDegraded shouldBe false
            }
            storage.names().single() shouldStartWith QUARANTINE_START
        }

        test("in a resource of several configurations is reset only in its own part") {
            val storage = memoryStorage()
            storage.put(config(UI_YAML), linesOf("window: [broken", "editor:", "  font: serif"))
            withStore(storage) { store ->
                val window = store.open(WINDOW) {
                    scope(ConfigScope.User, UI_YAML) { at = JsonPointer.of("window") }
                    onCorrupt = OnCorrupt.Reset
                }
                window.shouldBeInstanceOf<Opening.Corrupt>()
            }
            storage.put(config(UI_YAML), linesOf("window: 5", "editor:", "  font: serif"))
            withStore(storage) { store ->
                val window = store.opened(WINDOW) {
                    scope(ConfigScope.User, UI_YAML) { at = JsonPointer.of("window") }
                    onCorrupt = OnCorrupt.Reset
                }
                window.value.value shouldBe Window()
            }
            val text = storage.textOf(config(UI_YAML)).orEmpty()
            text shouldContain "font: serif"
            storage.names() shouldContainExactly listOf(UI_YAML)
        }
    }
})
