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

package com.davils.konfig.testing.storage

import com.davils.konfig.store.storage.KeyValueChange
import com.davils.konfig.store.storage.KeyValueListing
import com.davils.konfig.store.storage.KeyValueRead
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.testing.TestingLimits
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.yield

private const val KEY: String = "config:key"
private const val VALUE: String = "secret value"
private const val SHORT: Int = 4

class MemoryKeyValueStoreTest : FunSpec({
    coroutineTestScope = true

    context("a key-value store in memory") {
        test("refuses keys outside its alphabet and beyond its limits") {
            val store = MemoryKeyValueStore(maxKeyLength = SHORT, maxValueLength = SHORT, maxEntries = 1)
            store.set(key = "", value = "v") shouldBe StorageFailure.Unsupported
            store.set(key = "a b", value = "v") shouldBe StorageFailure.Unsupported
            store.set(key = "ä", value = "v") shouldBe StorageFailure.Unsupported
            store.remove("a/b") shouldBe StorageFailure.Unsupported
            store.set(key = "abcde", value = "v") shouldBe StorageFailure.TooLarge
            store.set(key = "aZ9$", value = "vvvvv") shouldBe StorageFailure.TooLarge
            store.set(key = "aZ9$", value = "vvvv") shouldBe null
            store.set(key = "aZ9$", value = "w") shouldBe null
            store.set(key = "b.-_", value = "v") shouldBe StorageFailure.QuotaExceeded
            store.size shouldBe 1
            store.snapshot() shouldBe mapOf("aZ9$" to "w")
        }

        test("reports its own changes and those it is told of") {
            val store = MemoryKeyValueStore()
            val changes = coroutineScope {
                val collected = async { store.changes().first() }
                yield()
                store.set(key = KEY, value = VALUE)
                collected.await()
            }
            changes shouldBe KeyValueChange.Changed(KEY)
            val resynchronized = coroutineScope {
                val collected = async { store.changes().first() }
                yield()
                store.emit(KeyValueChange.Resynchronized)
                collected.await()
            }
            resynchronized shouldBe KeyValueChange.Resynchronized
        }

        test("shows no key and no value") {
            val store = MemoryKeyValueStore()
            store.set(key = KEY, value = VALUE)
            store.toString() shouldBe "MemoryKeyValueStore(entries=1)"
            store.kind shouldBe "memory"
            store.get(KEY) shouldBe KeyValueRead.Value(VALUE)
            store.keys() shouldBe KeyValueListing.Listed(listOf(KEY))
            store.maxEntries shouldBe TestingLimits.MAX_MEMORY_ENTRIES
            MemoryKeyValueStore.DEFAULT_MAX_KEY_LENGTH shouldBe store.maxKeyLength
            MemoryKeyValueFixture.toString() shouldBe "MemoryKeyValueFixture"
        }

        test("refuses limits that are not positive or too large") {
            shouldThrow<IllegalArgumentException> { MemoryKeyValueStore(maxKeyLength = 0) }
            shouldThrow<IllegalArgumentException> { MemoryKeyValueStore(maxValueLength = 0) }
            shouldThrow<IllegalArgumentException> { MemoryKeyValueStore(maxEntries = 0) }
            shouldThrow<IllegalArgumentException> {
                MemoryKeyValueStore(
                    maxEntries = TestingLimits.MAX_MEMORY_ENTRIES + 1,
                )
            }
        }
    }
})
