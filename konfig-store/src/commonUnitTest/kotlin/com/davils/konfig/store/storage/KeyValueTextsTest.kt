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

import com.davils.konfetti.testing.testEventBus
import com.davils.konfig.store.ConfigEvent
import com.davils.konfig.store.ConfigResult
import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.fixture.FakeKeyValueStore
import com.davils.konfig.store.fixture.FaultyStorage
import com.davils.konfig.store.fixture.MAX_SIZE
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.onlyWhen
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.recorderOf
import com.davils.konfig.store.fixture.state
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.withStore
import com.davils.kore.testing.TestClock
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

private const val SERVER_YAML: String = "server.yaml"
private const val HEAD_KEY: String = "config:c:server.yaml:h"
private const val COMMENTED: String = "# c\r\nhost: x\r\n"
private const val CANONICAL: String = "host: x\n"
private const val WRITES: Int = 20
private const val STAMP_FIELD: Int = 2
private const val THIRD: Int = 3
private const val FOURTH: Int = 4
private const val HOST_Y: String = "host: y"
private const val JOURNAL: String = "server/journal"
private const val PORT_ONE: String = "port: 1"

private fun generationsOf(values: FakeKeyValueStore): Set<String> {
    val keys = values.values.keys.filter { key -> ":g:" in key }
    return keys.map { key -> key.substringAfter(":g:").substringBefore(':') }.toSet()
}

private suspend fun present(storage: ConfigStorage, maxSize: Long = MAX_SIZE): ResourceRead.Present =
    storage.read(config(SERVER_YAML), maxSize).shouldBeInstanceOf<ResourceRead.Present>()

class KeyValueTextsTest : FunSpec({
    coroutineTestScope = true

    context("a configuration text in a key-value storage") {
        test("is returned in its canonical form with the stamp of that form") {
            val storage = keyValueStorage(FakeKeyValueStore())
            storage.put(config(SERVER_YAML), "")
            present(storage) shouldBe ResourceRead.Present("{}\n", ResourceStamp.of("{}\n"))
            storage.canonicalOf(config(SERVER_YAML), "") shouldBe "{}\n"
            storage.put(config(SERVER_YAML), COMMENTED)
            present(storage) shouldBe ResourceRead.Present(CANONICAL, ResourceStamp.of(CANONICAL))
            storage.canonicalOf(config(SERVER_YAML), COMMENTED) shouldBe CANONICAL
            storage.canonicalOf(config(SERVER_YAML), CANONICAL) shouldBe CANONICAL
        }

        test("measures the text it returns against the most size") {
            val storage = keyValueStorage(FakeKeyValueStore())
            storage.put(config(SERVER_YAML), COMMENTED)
            present(storage, maxSize = CANONICAL.length.toLong())
            storage.read(config(SERVER_YAML), CANONICAL.length - 1L) shouldBe
                ResourceRead.TooLarge(CANONICAL.length.toLong())
        }

        test("compares a stamp with the stamp of the text it returns") {
            val storage = keyValueStorage(FakeKeyValueStore())
            storage.put(config(SERVER_YAML), COMMENTED)
            val read = present(storage)
            storage.write(
                resource = config(SERVER_YAML),
                text = linesOf(HOST_Y),
                ifUnchanged = ResourceStamp.of(COMMENTED),
                isPrivate = false,
            ) shouldBe ResourceWrite.Conflict
            storage.write(
                resource = config(SERVER_YAML),
                text = linesOf(HOST_Y),
                ifUnchanged = read.stamp,
                isPrivate = false,
            ) shouldBe ResourceWrite.Written
            storage.write(
                resource = config(SERVER_YAML),
                text = linesOf("host: z"),
                ifUnchanged = read.stamp,
                isPrivate = false,
            ) shouldBe ResourceWrite.Conflict
        }

        test("still takes the stamp of the returned text when its head records another one") {
            val values = FakeKeyValueStore()
            val storage = keyValueStorage(values)
            storage.put(config(SERVER_YAML), COMMENTED)
            val head = values.values.getValue(HEAD_KEY)
            val fields = head.split(';').toMutableList()
            fields[STAMP_FIELD] = ResourceStamp.of("other").value
            values.values[HEAD_KEY] = fields.joinToString(";")
            val read = present(storage)
            read.stamp shouldBe ResourceStamp.of(CANONICAL)
            storage.write(
                resource = config(SERVER_YAML),
                text = linesOf(HOST_Y),
                ifUnchanged = read.stamp,
                isPrivate = false,
            ) shouldBe ResourceWrite.Written
        }

        test("of the state is kept exactly") {
            val storage = keyValueStorage(FakeKeyValueStore())
            storage.put(state(JOURNAL), COMMENTED)
            storage.textOf(state(JOURNAL)) shouldBe COMMENTED
            storage.canonicalOf(state(JOURNAL), COMMENTED) shouldBe COMMENTED
        }

        test("is updated by a store that recognizes its own writes and detects conflicts") {
            val values = FakeKeyValueStore()
            val storage = keyValueStorage(values)
            storage.put(config(SERVER_YAML), linesOf("# kept by hand", PORT_ONE))
            val scope = CoroutineScope(currentCoroutineContext() + Job())
            val bus = testEventBus(scope)
            val recorder = recorderOf(bus)
            withStore(storage, block = { events = bus }) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 2) }.shouldBeInstanceOf<ConfigResult.Applied>()
                values.emit(KeyValueChange.Changed(HEAD_KEY))
                delay(1.seconds)
                config.update { server -> server.copy(port = THIRD) }.shouldBeInstanceOf<ConfigResult.Applied>()
                config.value.value.port shouldBe THIRD
                config.isDegraded shouldBe false
                recorder.payloads.filterIsInstance<ConfigEvent.Reloaded>().shouldBeEmpty()
                val read = present(storage)
                storage.put(config(SERVER_YAML), linesOf("port: 9"))
                storage.write(
                    resource = config(SERVER_YAML),
                    text = linesOf("port: 10"),
                    ifUnchanged = read.stamp,
                    isPrivate = false,
                ) shouldBe ResourceWrite.Conflict
            }
            scope.cancel()
        }
    }

    context("the generations of a key-value storage") {
        test("list the keys only on the first write and once per grace") {
            val values = FakeKeyValueStore()
            val clock = TestClock()
            val storage = keyValueStorage(values) {
                this.clock = clock
                grace = 1.hours
            }
            storage.put(config(SERVER_YAML), linesOf(PORT_ONE))
            values.listings shouldBe 1
            repeat(WRITES) { index ->
                storage.put(config(SERVER_YAML), linesOf("port: $index"))
                present(storage)
            }
            values.listings shouldBe 1
            clock.advanceBy(2.hours)
            storage.put(config(SERVER_YAML), linesOf(PORT_ONE))
            values.listings shouldBe 2
        }

        test("keep a bounded number of earlier generations and remove them after the grace") {
            val values = FakeKeyValueStore()
            val clock = TestClock()
            val storage = keyValueStorage(values) {
                this.clock = clock
                grace = 1.hours
            }
            repeat(WRITES) { index ->
                clock.advanceBy(1.seconds)
                storage.put(config(SERVER_YAML), linesOf("port: $index"))
            }
            generationsOf(values).size shouldBeLessThanOrEqual StoreLimits.MAX_RETIRED_GENERATIONS + 1
            clock.advanceBy(2.hours)
            storage.put(config(SERVER_YAML), linesOf(PORT_ONE))
            generationsOf(values).size shouldBe 1
            storage.delete(config(SERVER_YAML), ifUnchanged = null) shouldBe ResourceWrite.Written
            values.values.keys.shouldBeEmpty()
        }

        test("remove orphans without a head but keep those whose head cannot be read") {
            val values = FakeKeyValueStore()
            val clock = TestClock()
            clock.advanceBy(2.hours)
            val storage = keyValueStorage(values) {
                this.clock = clock
                grace = 1.hours
            }
            val orphan = "config:c:other.yaml:g:0-1:a"
            val guarded = "config:c:kept.yaml:i:0-1:0"
            val unparsed = "config:c:odd.yaml:g:0-1:a"
            val strangers = listOf(
                "other:c:a.yaml:g:0-1:a",
                "config:x:a.yaml:g:0-1:a",
                "config:c:a.yaml:z:0-1:a",
                "config:c",
            )
            values.values[orphan] = "1"
            values.values[guarded] = "a"
            values.values[unparsed] = "1"
            values.values["config:c:odd.yaml:h"] = "nonsense"
            strangers.forEach { key -> values.values[key] = "1" }
            values.getOverride = { key ->
                onlyWhen(
                    isAffected = key == "config:c:kept.yaml:h",
                    result = KeyValueRead.Failed(StorageFailure.Failed),
                )
            }
            storage.put(config(SERVER_YAML), linesOf(PORT_ONE))
            values.values.containsKey(orphan) shouldBe false
            values.values.containsKey(guarded) shouldBe true
            values.values.containsKey(unparsed) shouldBe true
            strangers.forEach { key -> values.values.containsKey(key) shouldBe true }
        }

        test("keep the current generation of every resource however old it is") {
            val values = FakeKeyValueStore()
            val clock = TestClock()
            val storage = keyValueStorage(values) {
                this.clock = clock
                grace = 1.hours
            }
            storage.put(config(SERVER_YAML), linesOf(PORT_ONE))
            val second = keyValueStorage(values) {
                this.clock = clock
                grace = 1.hours
            }
            clock.advanceBy(2.hours)
            second.put(config("other.yaml"), linesOf(PORT_ONE))
            present(storage).text shouldBe linesOf(PORT_ONE)
        }

        test("leave an earlier generation whose index is gone to the sweep") {
            val values = FakeKeyValueStore()
            val clock = TestClock()
            val storage = keyValueStorage(values) {
                this.clock = clock
                grace = 1.hours
            }
            storage.put(config(SERVER_YAML), linesOf(PORT_ONE))
            val index = values.values.keys.first { key -> ":i:" in key }
            values.values.remove(index)
            storage.put(config(SERVER_YAML), linesOf(HOST_Y))
            clock.advanceBy(2.hours)
            storage.put(config(SERVER_YAML), linesOf(PORT_ONE))
            generationsOf(values).size shouldBe 1
        }

        test("refuse a stamp when the text cannot be read") {
            val values = FakeKeyValueStore()
            val storage = keyValueStorage(values)
            storage.put(config(SERVER_YAML), linesOf(PORT_ONE))
            val leaf = values.values.keys.first { key -> ":g:" in key }
            values.values.remove(leaf)
            storage.write(
                resource = config(SERVER_YAML),
                text = linesOf(HOST_Y),
                ifUnchanged = ResourceStamp.of("stale"),
                isPrivate = false,
            ) shouldBe ResourceWrite.Conflict
        }
    }

    context("the watch of a storage") {
        test("may omit own writes, as the store never relies on them") {
            val storage = FaultyStorage(memoryStorage())
            storage.changes = emptyFlow()
            withStore(storage) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 2) }.shouldBeInstanceOf<ConfigResult.Applied>()
                config.update { server -> server.copy(port = THIRD) }.shouldBeInstanceOf<ConfigResult.Applied>()
                config.value.value.port shouldBe THIRD
                config.isDegraded shouldBe false
                storage.put(config(SERVER_YAML), linesOf("port: $FOURTH"))
                config.reload().shouldBeInstanceOf<ConfigResult.Applied>()
                config.value.value.port shouldBe FOURTH
            }
        }
    }

    context("a lock released twice") {
        test("never frees a lock another holder has taken since") {
            listOf(memoryStorage(), keyValueStorage(FakeKeyValueStore())).forEach { storage ->
                val first = storage.lock(config(SERVER_YAML), 1.seconds).shouldBeInstanceOf<ResourceLocking.Locked>()
                first.lock.release()
                val second = storage.lock(config(SERVER_YAML), 1.seconds).shouldBeInstanceOf<ResourceLocking.Locked>()
                first.lock.release()
                storage.lock(config(SERVER_YAML), Duration.ZERO) shouldBe ResourceLocking.Failed(StorageFailure.Locked)
                second.lock.release()
                storage.lock(config(SERVER_YAML), Duration.ZERO).shouldBeInstanceOf<ResourceLocking.Locked>()
            }
        }
    }
})
