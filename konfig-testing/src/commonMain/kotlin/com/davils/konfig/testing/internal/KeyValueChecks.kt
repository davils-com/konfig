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

package com.davils.konfig.testing.internal

import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.storage.KeyValueListing
import com.davils.konfig.store.storage.KeyValueRead
import com.davils.konfig.store.storage.KeyValueStore
import com.davils.konfig.store.storage.keyValueStorage
import com.davils.konfig.testing.storage.KeyValueFixture
import com.davils.konfig.testing.storage.StorageCheck

private const val GROUP: String = "key-value"
private const val KEY: String = "config:key"
private const val OTHER_KEY: String = "config:other"
private const val ALPHABET: String = "abcxyzABCXYZ0189.-_$:"
private const val MAX_CHECKED_LENGTH: Int = 4_096

internal class KeyValueChecks(private val fixture: KeyValueFixture) {
    fun checks(): List<StorageCheck> = listOf(
        check("reads nothing from a key that was never set") { store ->
            expect("Reading a new key", store.get(KEY)) toBe KeyValueRead.Absent
        },
        check("reads the value set last") { store ->
            expect("Setting a key", store.set(key = KEY, value = ContractTexts.TEXT)) toBe null
            expect("Reading a set key", store.get(KEY)) toBe KeyValueRead.Value(ContractTexts.TEXT)
            expect("Setting a key again", store.set(key = KEY, value = ContractTexts.OTHER)) toBe null
            expect("Reading a key set again", store.get(KEY)) toBe KeyValueRead.Value(ContractTexts.OTHER)
        },
        check("removes a key, and removing a missing key succeeds") { store ->
            store.set(key = KEY, value = ContractTexts.TEXT)
            expect("Removing a key", store.remove(KEY)) toBe null
            expect("Reading a removed key", store.get(KEY)) toBe KeyValueRead.Absent
            expect("Removing a missing key", store.remove(KEY)) toBe null
        },
        check("keeps every value exactly as it was set, up to its longest value") { store ->
            val longest = "v".repeat(minOf(a = store.maxValueLength, b = StoreLimits.MAX_VALUE_LENGTH))
            val values = ContractTexts.EXACT.filter { value -> value.length <= store.maxValueLength } + longest
            values.forEachIndexed { index, value ->
                expect("Setting the exact value $index", store.set(key = KEY, value = value)) toBe null
                expect("Reading the exact value $index", store.get(KEY)) toBe KeyValueRead.Value(value)
            }
        },
        check("takes a key of every allowed character up to its longest key") { store ->
            val length = minOf(a = store.maxKeyLength, b = MAX_CHECKED_LENGTH)
            val key = (0 until length).map { index -> ALPHABET[index % ALPHABET.length] }.joinToString("")
            expect("Setting the longest key", store.set(key = key, value = ContractTexts.TEXT)) toBe null
            expect("Reading the longest key", store.get(key)) toBe KeyValueRead.Value(ContractTexts.TEXT)
        },
        check("lists exactly the keys it holds") { store ->
            store.set(key = KEY, value = ContractTexts.TEXT)
            store.set(key = OTHER_KEY, value = ContractTexts.TEXT)
            expect("Listing the keys", store.keys()) toBe KeyValueListing.Listed(listOf(KEY, OTHER_KEY))
            store.remove(KEY)
            expect("Listing after a removal", store.keys()) toBe KeyValueListing.Listed(listOf(OTHER_KEY))
        },
        StorageCheck(group = GROUP, name = "leaves the old or the new texts after a crash between two keys") {
            crashedBetweenKeys()
        },
    )

    private fun check(name: String, body: suspend (KeyValueStore) -> Unit): StorageCheck =
        StorageCheck(group = GROUP, name = name) { fixture.use { store -> body(store) } }

    private suspend fun crashedBetweenKeys() {
        var steps = 0
        fixture.use { store ->
            CrashScenario.seeded(keyValueStorage(store))
            val counting = CrashingKeyValueStore(store, crashAfter = null)
            CrashScenario.written(keyValueStorage(counting))
            steps = counting.mutations
        }
        val outcomes = mutableSetOf<Pair<String, Int>>()
        repeat(steps) { step ->
            fixture.use { store ->
                CrashScenario.seeded(keyValueStorage(store))
                CrashScenario.crashed { CrashScenario.written(keyValueStorage(CrashingKeyValueStore(store, step))) }
                outcomes += CrashScenario.recovered(keyValueStorage(store))
            }
        }
        expect("The values recovered after a crash between two keys", outcomes.toSet()) toBe CrashScenario.OUTCOMES
    }
}
