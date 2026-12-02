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
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.configuration
import com.davils.konfig.core.policy.OnPlaintextSecret
import com.davils.konfig.store.fixture.Server
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.memoryStorage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.seconds

private const val SERVER_YAML: String = "server.yaml"
private const val SHORT: Int = 64
private const val LONG_HOST: Int = 100
private const val NO_VERSION: Int = 8
private const val MIGRATED: Int = 24
private const val DOWNGRADED: Int = 28
private const val ADDRESS: String = "address"

private fun tiny(length: Int): ConfigDefinition<Server> = configuration("server") {
    policies { onPlaintextSecret = OnPlaintextSecret.Allow }
    limits { maxTextLength = length }
}

private fun migrating(length: Int): ConfigDefinition<Server> = configuration("server") {
    version = 2
    unversioned = 1
    policies { onPlaintextSecret = OnPlaintextSecret.Allow }
    limits { maxTextLength = length }
    migration(from = 1) {
        up { rename(JsonPointer.of(ADDRESS), "host") }
        down { rename(JsonPointer.of("host"), ADDRESS) }
    }
}

private fun ConfigResult.shouldBeUnwritable() {
    val rejected = shouldBeInstanceOf<ConfigResult.Rejected>()
    rejected.diagnostics.map { diagnostic -> diagnostic.code } shouldBe listOf(ConfigurationViolationCodes.UNWRITABLE)
}

private suspend fun unwritten(storage: ConfigStorage, text: String?) {
    storage.textOf(config(SERVER_YAML)) shouldBe text
}

class UnwritableTest : FunSpec({
    coroutineTestScope = true

    context("a value that cannot be written") {
        test("is rejected by an update and nothing is written") {
            val storage = memoryStorage()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(tiny(SHORT))
                val long = "h".repeat(LONG_HOST)
                config.update { server -> server.copy(host = long) }.shouldBeUnwritable()
                config.value.value shouldBe Server()
                config.isDegraded shouldBe false
            }
            unwritten(storage, text = null)
        }

        test("is rejected by a coalesced update at once") {
            val storage = memoryStorage()
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(tiny(SHORT)) { coalescing { debounce = 1.seconds } }
                val long = "h".repeat(LONG_HOST)
                config.update { server -> server.copy(host = long) }.shouldBeUnwritable()
                config.flush() shouldBe ConfigResult.Unchanged
            }
            unwritten(storage, text = null)
        }
    }

    context("a text that cannot be written") {
        test("refuses to create the resource of a collection item") {
            val storage = memoryStorage()
            withStore(storage, block = { isWatching = false }) { store ->
                val hosts = store.collection(tiny(NO_VERSION), "hosts")
                hosts.put("alpha", Server()).shouldBeUnwritable()
            }
            storage.textOf(config("hosts/alpha.yaml")) shouldBe null
        }

        test("leaves a damaged resource alone when its template cannot be written") {
            val storage = memoryStorage()
            val broken = "port: [broken\n"
            storage.put(config(SERVER_YAML), broken)
            withStore(storage, block = { isWatching = false }) { store ->
                store.open(tiny(SHORT)) { onCorrupt = OnCorrupt.Reset }.shouldBeInstanceOf<Opening.Corrupt>()
            }
            unwritten(storage, text = broken)
        }

        test("refuses to open a resource whose migrated text cannot be written") {
            val storage = memoryStorage()
            val old = linesOf("$ADDRESS: a.example")
            storage.put(config(SERVER_YAML), old)
            withStore(storage, block = { isWatching = false }) { store ->
                val invalid = store.open(migrating(MIGRATED)).shouldBeInstanceOf<Opening.Invalid>()
                invalid.diagnostics.map { diagnostic -> diagnostic.code } shouldBe
                    listOf(ConfigurationViolationCodes.UNWRITABLE)
            }
            unwritten(storage, text = old)
        }

        test("refuses a downgrade whose text cannot be written") {
            val storage = memoryStorage()
            val current = linesOf($$"$version: 2", "host: a.example")
            storage.put(config(SERVER_YAML), current)
            withStore(storage, block = { isWatching = false }) { store ->
                val config = store.opened(migrating(DOWNGRADED))
                config.downgrade(1).shouldBeUnwritable()
            }
            unwritten(storage, text = current)
        }
    }
})
