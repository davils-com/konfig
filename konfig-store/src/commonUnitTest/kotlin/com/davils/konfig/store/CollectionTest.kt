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

import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.Server
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.store.storage.memoryStorage
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

private const val PORT_LINE: String = "port: 1"

private const val HOSTS: String = "hosts"
private const val ALPHA: String = "alpha"
private const val BETA: String = "beta"
private const val ALPHA_YAML: String = "hosts/alpha.yaml"

class CollectionTest : FunSpec({
    coroutineTestScope = true

    context("a collection") {
        test("opens one configuration per resource of its directory") {
            val storage = memoryStorage()
            storage.put(config(ALPHA_YAML), linesOf(PORT_LINE))
            storage.put(config("hosts/beta.yaml"), linesOf("port: 2"))
            storage.put(config("hosts/notes.txt"), "text")
            storage.put(config("hosts/Bad_Name.yaml"), linesOf("port: 3"))
            withStore(storage) { store ->
                val hosts = store.collection(SERVER, HOSTS)
                hosts.items.value.keys shouldContainExactly setOf(ALPHA, BETA)
                val beta = hosts.items.value.getValue(BETA)
                beta.value.value.port shouldBe 2
                hosts.definition shouldBe SERVER
                hosts.directory shouldBe HOSTS
                hosts.toString() shouldContain "items=2"
                store.configs.size shouldBe 2
            }
        }

        test("puts and removes items through the journal") {
            val storage = memoryStorage()
            withStore(storage) { store ->
                val hosts = store.collection(SERVER, HOSTS)
                hosts.put(ALPHA, Server(port = 4)).shouldBeInstanceOf<ConfigResult.Applied>()
                storage.textOf(config(ALPHA_YAML)).orEmpty() shouldContain "port: 4"
                hosts.put(ALPHA, Server(port = 5)).shouldBeInstanceOf<ConfigResult.Applied>()
                hosts.remove(ALPHA).shouldBeInstanceOf<ConfigResult.Applied>()
                storage.textOf(config(ALPHA_YAML)) shouldBe null
                hosts.items.value.keys
                    .shouldBeEmpty()
                hosts.remove(ALPHA) shouldBe ConfigResult.Unchanged
                hosts.put("Not Valid", Server()).shouldBeInstanceOf<ConfigResult.Rejected>()
            }
        }

        test("follows its directory") {
            val storage = memoryStorage()
            withStore(storage) { store ->
                val hosts = store.collection(SERVER, HOSTS)
                storage.put(config(ALPHA_YAML), linesOf(PORT_LINE))
                delay(1.seconds)
                hosts.items.value.keys shouldContainExactly setOf(ALPHA)
                storage.delete(config(ALPHA_YAML), ifUnchanged = null)
                delay(1.seconds)
                hosts.items.value.keys
                    .shouldBeEmpty()
            }
        }

        test("reports the items it cannot open") {
            val storage = memoryStorage()
            storage.put(config(ALPHA_YAML), "port: [broken\n")
            withStore(storage) { store ->
                val hosts = store.collection(SERVER, "hosts")
                hosts.refused.value
                    .getValue(ALPHA)
                    .shouldBeInstanceOf<Opening.Corrupt>()
                hosts.put(ALPHA, Server()) shouldBe ConfigResult.Failed(ALPHA_YAML, StorageFailure.Corrupt)
                storage.put(config(ALPHA_YAML), linesOf(PORT_LINE))
                hosts.refresh() shouldBe ConfigResult.Unchanged
                hosts.items.value.keys shouldContainExactly setOf(ALPHA)
                hosts.refused.value.keys
                    .shouldBeEmpty()
            }
        }

        test("closes its items, is closed with its store and refuses an invalid directory") {
            withStore(memoryStorage()) { store ->
                val hosts = store.collection(SERVER, "")
                hosts.put(ALPHA, Server()).shouldBeInstanceOf<ConfigResult.Applied>()
                hosts.close()
                hosts.close()
                hosts.isClosed shouldBe true
                hosts.items.value.keys
                    .shouldBeEmpty()
                hosts.refresh() shouldBe ConfigResult.Closed
                store.configs.shouldBeEmpty()
                val others = store.collection(SERVER, HOSTS)
                store.close()
                others.isClosed shouldBe true
                shouldThrow<IllegalArgumentException> { store.collection(SERVER, "../up") }
            }
        }
    }
})
