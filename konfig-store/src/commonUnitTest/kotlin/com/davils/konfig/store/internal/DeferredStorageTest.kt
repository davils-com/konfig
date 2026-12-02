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

package com.davils.konfig.store.internal

import com.davils.konfig.store.fixture.MAX_SIZE
import com.davils.konfig.store.fixture.Opener
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.firstOf
import com.davils.konfig.store.fixture.released
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceChange
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceWrite
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.yield
import kotlin.time.Duration.Companion.seconds

private const val KIND: String = "deferred"
private const val NAME: String = "server.yaml"
private const val TEXT: String = "port: 8080\n"

class DeferredStorageTest : FunSpec({
    coroutineTestScope = true

    context("before the first access") {
        test("opens nothing and names its kind") {
            val opener = Opener()
            val storage = DeferredStorage(kind = KIND, opener = opener::open)

            storage.kind shouldBe KIND
            storage.isReadOnly shouldBe false
            storage.canonicalOf(config(NAME), TEXT) shouldBe TEXT
            storage.toString() shouldContain "isOpened=false"
            opener.opens.size shouldBe 0
        }

        test("closes nothing when it is released") {
            val opener = Opener()
            val storage = DeferredStorage(kind = KIND, opener = opener::open)

            storage.release()

            opener.opens.size shouldBe 0
            opener.closes.size shouldBe 0
        }
    }

    context("an access") {
        test("opens the storage once and passes every call on") {
            val opener = Opener()
            val storage = DeferredStorage(kind = KIND, opener = opener::open)

            val written = storage.write(resource = config(NAME), text = TEXT, ifUnchanged = null, isPrivate = false)
            written shouldBe ResourceWrite.Written
            val read = storage.read(config(NAME), MAX_SIZE).shouldBeInstanceOf<ResourceRead.Present>()
            read.text shouldBe TEXT
            storage.list(ResourceArea.Config, "").shouldBeInstanceOf<ResourceListing.Listed>()
            released(storage.lock(config(NAME), 1.seconds))
            storage.canonicalOf(config(NAME), TEXT) shouldBe TEXT
            storage.isReadOnly shouldBe false
            storage.delete(config(NAME), ifUnchanged = read.stamp) shouldBe ResourceWrite.Written

            opener.opens.size shouldBe 1
            storage.toString() shouldContain "isOpened=true"
        }

        test("watches the storage it opens") {
            val storage = DeferredStorage(kind = KIND, opener = Opener()::open)
            val changes = coroutineScope {
                val collected = async { storage.watch().firstOf(1) }
                yield()
                storage.write(resource = config(NAME), text = TEXT, ifUnchanged = null, isPrivate = false)
                collected.await()
            }

            changes.first() shouldBe ResourceChange.Changed(config(NAME))
        }
    }

    context("the release") {
        test("closes the opened storage once") {
            val opener = Opener()
            val storage = DeferredStorage(kind = KIND, opener = opener::open)
            storage.read(config(NAME), MAX_SIZE)

            storage.release()

            opener.closes.size shouldBe 1
        }

        test("closes a storage opened after it at once") {
            val opener = Opener()
            val storage = DeferredStorage(kind = KIND, opener = opener::open)
            storage.release()

            storage.read(config(NAME), MAX_SIZE)

            opener.opens.size shouldBe 1
            opener.closes.size shouldBe 1
        }
    }
})
