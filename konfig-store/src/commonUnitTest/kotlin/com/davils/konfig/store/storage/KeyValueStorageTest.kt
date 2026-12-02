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

package com.davils.konfig.store.storage

import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.fixture.FakeKeyValueStore
import com.davils.konfig.store.fixture.MAX_SIZE
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.firstOf
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.state
import com.davils.kore.testing.TestClock
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeIn
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.yield
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

private const val SERVER_YAML: String = "server.yaml"
private const val HEAD_KEY: String = "config:c:server.yaml:h"
private val OLD_TEXT: String = linesOf($$"$version: 1", "port: 1", "host: old.example")
private val NEW_TEXT: String = linesOf($$"$version: 1", "port: 2", "host: new.example", "tags: [a, b]")

private suspend fun ConfigStorage.read(name: String): ResourceRead = read(config(name), MAX_SIZE)

private suspend fun ConfigStorage.write(name: String, text: String, ifUnchanged: ResourceStamp? = null): ResourceWrite =
    write(resource = config(name), text = text, ifUnchanged = ifUnchanged, isPrivate = false)

class KeyValueStorageTest : FunSpec({
    coroutineTestScope = true

    context("writing and reading") {
        test("keeps one key per value and reads the same values back with the stamp of the written text") {
            val values = FakeKeyValueStore()
            val storage = keyValueStorage(values)
            storage.write(name = SERVER_YAML, text = NEW_TEXT) shouldBe ResourceWrite.Written
            val keys = values.values.keys
                .filter { key -> ":g:" in key }
                .map { key -> key.substringAfterLast(':') }
            keys shouldContainExactly listOf("$24version", "port", "host", "tags")
            val read = storage.read(SERVER_YAML).shouldBeInstanceOf<ResourceRead.Present>()
            read.stamp shouldBe ResourceStamp.of(NEW_TEXT)
            read.text shouldContain "port: 2"
            read.text shouldContain "host: new.example"
            storage.kind shouldBe "fake"
            storage.isReadOnly shouldBe false
            storage.toString() shouldContain "config:"
        }

        test("keeps a text that is no mapping and every state record verbatim in chunks") {
            val values = FakeKeyValueStore(maxValueLength = 4)
            val storage = keyValueStorage(values)
            storage.write(name = SERVER_YAML, text = "- a\n- b\n") shouldBe ResourceWrite.Written
            storage.read(SERVER_YAML).shouldBeInstanceOf<ResourceRead.Present>().text shouldBe "- a\n- b\n"
            val record = "id: x\nentries: []\n"
            storage.write(
                resource = state("server/journal"),
                text = record,
                ifUnchanged = null,
                isPrivate = true,
            ) shouldBe
                ResourceWrite.Written
            storage.read(state("server/journal"), MAX_SIZE).shouldBeInstanceOf<ResourceRead.Present>().text shouldBe
                record
        }

        test("refuses a resource larger than the read allows") {
            val storage = keyValueStorage(FakeKeyValueStore())
            storage.write(name = SERVER_YAML, text = OLD_TEXT)
            storage.read(config(SERVER_YAML), maxSize = 1L).shouldBeInstanceOf<ResourceRead.TooLarge>()
            storage.read("missing.yaml") shouldBe ResourceRead.Absent
        }

        test("writes only over the stamp it expects") {
            val storage = keyValueStorage(FakeKeyValueStore())
            storage.write(
                name = SERVER_YAML,
                text = OLD_TEXT,
                ifUnchanged = ResourceStamp.ABSENT,
            ) shouldBe ResourceWrite.Written
            storage.write(
                name = SERVER_YAML,
                text = NEW_TEXT,
                ifUnchanged = ResourceStamp.ABSENT,
            ) shouldBe ResourceWrite.Conflict
            storage.write(name = SERVER_YAML, text = NEW_TEXT, ifUnchanged = ResourceStamp.of(OLD_TEXT)) shouldBe
                ResourceWrite.Written
            storage.delete(config(SERVER_YAML), ifUnchanged = ResourceStamp.of(OLD_TEXT)) shouldBe
                ResourceWrite.Conflict
            storage.delete(config(SERVER_YAML), ifUnchanged = ResourceStamp.of(NEW_TEXT)) shouldBe
                ResourceWrite.Written
            storage.delete(config(SERVER_YAML), ifUnchanged = null) shouldBe ResourceWrite.Written
            storage.read(SERVER_YAML) shouldBe ResourceRead.Absent
        }
    }

    context("generations") {
        test("show every reader the old or the new text while a write goes on") {
            val values = FakeKeyValueStore()
            val writer = keyValueStorage(values)
            val reader = keyValueStorage(values)
            writer.write(name = SERVER_YAML, text = OLD_TEXT)
            val seen = mutableListOf<ResourceStamp>()
            values.beforeMutation = {
                val read = reader.read(SERVER_YAML).shouldBeInstanceOf<ResourceRead.Present>()
                seen += read.stamp
            }
            writer.write(name = SERVER_YAML, text = NEW_TEXT) shouldBe ResourceWrite.Written
            val old = ResourceStamp.of(writer.canonicalOf(config(SERVER_YAML), OLD_TEXT))
            val new = ResourceStamp.of(writer.canonicalOf(config(SERVER_YAML), NEW_TEXT))
            seen.forEach { stamp -> stamp shouldBeIn listOf(old, new) }
            seen.first() shouldBe old
            values.beforeMutation = {}
            reader.read(SERVER_YAML).shouldBeInstanceOf<ResourceRead.Present>().stamp shouldBe new
            values.values.keys.count { key -> ":g:" in key } shouldBe OLD_LEAVES + NEW_LEAVES
        }

        test("remove the keys of a failed write and keep the old generation") {
            val values = FakeKeyValueStore()
            val storage = keyValueStorage(values)
            storage.write(name = SERVER_YAML, text = OLD_TEXT)
            val keys = values.values.keys.toList()
            values.failAfter = values.mutations + 2
            storage.write(
                name = SERVER_YAML,
                text = NEW_TEXT,
            ) shouldBe ResourceWrite.Failed(StorageFailure.QuotaExceeded)
            values.failAfter = null
            values.values.keys.toList() shouldBe keys
            storage.read(SERVER_YAML).shouldBeInstanceOf<ResourceRead.Present>().stamp shouldBe
                ResourceStamp.of(OLD_TEXT)
        }

        test("remove the keys a crashed write left once they are older than the grace") {
            val values = FakeKeyValueStore()
            val clock = TestClock()
            val storage = keyValueStorage(values) {
                this.clock = clock
                grace = 1.hours
            }
            storage.write(name = SERVER_YAML, text = OLD_TEXT)
            values.crashAfter = values.mutations + 2
            runCatchingCrash { storage.write(name = SERVER_YAML, text = NEW_TEXT) }
            values.crashAfter = null
            val orphaned = values.values.size
            storage.write(name = SERVER_YAML, text = OLD_TEXT)
            (values.values.size > OLD_LEAVES) shouldBe true
            clock.advanceBy(2.hours)
            storage.write(name = SERVER_YAML, text = NEW_TEXT)
            values.values.size shouldBe NEW_LEAVES + 2
            (orphaned > OLD_LEAVES) shouldBe true
        }

        test("read again while the keys do not add up and give up after a few tries") {
            val values = FakeKeyValueStore()
            val storage = keyValueStorage(values)
            storage.write(name = SERVER_YAML, text = OLD_TEXT)
            val key = values.values.keys.first { candidate -> candidate.endsWith(":port") }
            values.values.remove(key)
            storage.read(SERVER_YAML) shouldBe ResourceRead.Failed(StorageFailure.Unavailable)
        }

        test("report a damaged head or value as corrupt") {
            val values = FakeKeyValueStore()
            val storage = keyValueStorage(values)
            storage.write(name = SERVER_YAML, text = OLD_TEXT)
            val key = values.values.keys.first { candidate -> candidate.endsWith(":port") }
            values.values[key] = "[broken"
            storage.read(SERVER_YAML) shouldBe ResourceRead.Failed(StorageFailure.Corrupt)
            values.values[HEAD_KEY] = "nonsense"
            storage.read(SERVER_YAML) shouldBe ResourceRead.Failed(StorageFailure.Corrupt)
            storage.write(name = SERVER_YAML, text = OLD_TEXT) shouldBe ResourceWrite.Failed(StorageFailure.Corrupt)
        }
    }

    context("limits") {
        test("take as many keys as allowed and refuse one more before writing anything") {
            val values = FakeKeyValueStore()
            val storage = keyValueStorage(values) { maxKeys = NEW_LEAVES + 1 }
            storage.write(name = SERVER_YAML, text = NEW_TEXT) shouldBe ResourceWrite.Written
            val more = NEW_TEXT + "threads: 2\n"
            val before = values.mutations
            storage.write(name = SERVER_YAML, text = more) shouldBe ResourceWrite.Failed(StorageFailure.TooMany)
            values.mutations shouldBe before
        }

        test("take a value as long as allowed and refuse a longer one") {
            val values = FakeKeyValueStore()
            val storage = keyValueStorage(values) { maxValueLength = 6 }
            storage.write(name = SERVER_YAML, text = linesOf("a: '1234'")) shouldBe ResourceWrite.Written
            storage.write(
                name = SERVER_YAML,
                text = linesOf("a: '12345'"),
            ) shouldBe ResourceWrite.Failed(StorageFailure.TooLarge)
        }

        test("refuse a key longer than the store takes") {
            val storage = keyValueStorage(FakeKeyValueStore(maxKeyLength = KEY_LIMIT))
            storage.write(name = SERVER_YAML, text = "a: 1\n") shouldBe ResourceWrite.Written
            storage.write(name = SERVER_YAML, text = "averyveryveryverylongkey: 1\n") shouldBe
                ResourceWrite.Failed(StorageFailure.TooLarge)
        }

        test("check the declaration of the storage") {
            listOf<KeyValueStorageBuilder.() -> Unit>(
                { prefix = "" },
                { prefix = "a/b" },
                { prefix = "p".repeat(KEY_PREFIX_LIMIT + 1) },
                { maxKeys = 0 },
                { maxKeys = StoreLimits.HARD_KEYS + 1 },
                { maxValueLength = 0 },
                { maxValueLength = StoreLimits.HARD_VALUE_LENGTH + 1 },
                { grace = (-1).seconds },
            ).forEach { block -> builderOf(block).validate().isValid shouldBe false }
            val options = builderOf {
                prefix = "p".repeat(KEY_PREFIX_LIMIT)
                maxKeys = StoreLimits.HARD_KEYS
                maxValueLength = StoreLimits.HARD_VALUE_LENGTH
            }.build()
            options.toString() shouldContain "maxKeys=${StoreLimits.HARD_KEYS}"
        }
    }

    context("listing, locking and watching") {
        test("lists the resources of a directory") {
            val storage = keyValueStorage(FakeKeyValueStore())
            storage.write(name = "hosts/alpha.yaml", text = OLD_TEXT)
            storage.write(name = "hosts/beta.yaml", text = OLD_TEXT)
            storage.write(name = SERVER_YAML, text = OLD_TEXT)
            storage.list(
                ResourceArea.Config,
                "hosts",
            ) shouldBe ResourceListing.Listed(listOf("alpha.yaml", "beta.yaml"))
            storage.list(ResourceArea.Config, "") shouldBe ResourceListing.Listed(listOf(SERVER_YAML))
            storage.list(ResourceArea.State, "") shouldBe ResourceListing.Listed(emptyList())
        }

        test("passes on the failures of the store") {
            val values = FakeKeyValueStore()
            val storage = keyValueStorage(values)
            storage.write(name = SERVER_YAML, text = OLD_TEXT)
            values.listFailure = StorageFailure.Unavailable
            storage.list(ResourceArea.Config, "") shouldBe ResourceListing.Failed(StorageFailure.Unavailable)
            storage.read(SERVER_YAML).shouldBeInstanceOf<ResourceRead.Present>()
            values.listFailure = null
            values.readFailure = StorageFailure.Failed
            storage.read(SERVER_YAML) shouldBe ResourceRead.Failed(StorageFailure.Failed)
            storage.write(name = SERVER_YAML, text = NEW_TEXT) shouldBe ResourceWrite.Failed(StorageFailure.Failed)
            values.readFailure = null
            values.removeFailure = StorageFailure.AccessDenied
            storage.delete(config(SERVER_YAML), ifUnchanged = null) shouldBe
                ResourceWrite.Failed(StorageFailure.AccessDenied)
        }

        test("locks through the store") {
            val storage = keyValueStorage(FakeKeyValueStore())
            val held = storage.lock(config(SERVER_YAML), 1.seconds).shouldBeInstanceOf<ResourceLocking.Locked>()
            storage.lock(config(SERVER_YAML), 1.seconds) shouldBe ResourceLocking.Failed(StorageFailure.Locked)
            held.lock.release()
            storage.lock(config(SERVER_YAML), 1.seconds).shouldBeInstanceOf<ResourceLocking.Locked>()
        }

        test("reports the changes of the head keys of configuration texts") {
            val values = FakeKeyValueStore()
            val storage = keyValueStorage(values)
            val collected = coroutineScope {
                val job = async { storage.watch().firstOf(2) }
                yield()
                values.emit(KeyValueChange.Changed("config:c:server.yaml:g:x:port"))
                values.emit(KeyValueChange.Changed("config:s:server$2Fjournal:h"))
                values.emit(KeyValueChange.Changed("other:c:server.yaml:h"))
                values.emit(KeyValueChange.Changed("config:c::h"))
                values.emit(KeyValueChange.Changed(HEAD_KEY))
                values.emit(KeyValueChange.Resynchronized)
                job.await()
            }
            collected shouldBe listOf(ResourceChange.Changed(config(SERVER_YAML)), ResourceChange.Resynchronized)
        }
    }
})

private const val KEY_PREFIX_LIMIT: Int = 64
private const val KEY_LIMIT: Int = 70
private const val OLD_LEAVES: Int = 3
private const val NEW_LEAVES: Int = 4

private fun builderOf(block: KeyValueStorageBuilder.() -> Unit): KeyValueStorageBuilder {
    val builder = KeyValueStorageBuilder()
    builder.block()
    return builder
}

private suspend fun runCatchingCrash(block: suspend () -> Unit) {
    shouldThrow<IllegalStateException> { block() }
}
