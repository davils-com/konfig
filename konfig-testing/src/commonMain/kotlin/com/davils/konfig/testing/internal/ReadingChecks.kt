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

import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.testing.internal.ContractTexts.canonical
import com.davils.konfig.testing.internal.ContractTexts.config
import com.davils.konfig.testing.internal.ContractTexts.present
import com.davils.konfig.testing.internal.ContractTexts.put
import com.davils.konfig.testing.internal.ContractTexts.readOf
import com.davils.konfig.testing.internal.ContractTexts.state
import com.davils.konfig.testing.storage.StorageCheck
import com.davils.konfig.testing.storage.StorageFixture

private const val NESTED: String = "hosts/server.yaml"

internal class ReadingChecks(fixture: StorageFixture) {
    private val group: CheckGroup = CheckGroup("reading", fixture)

    fun checks(): List<StorageCheck> = listOf(
        group.check("reads nothing from a resource that was never written") { storage ->
            val read = storage.readOf(config(ContractTexts.SERVER))
            expect("Reading a new resource", read) toBe ResourceRead.Absent
        },
        group.check("reads a written text in its canonical form with the stamp of what it reads") { storage ->
            val server = config(ContractTexts.SERVER)
            storage.put(server, ContractTexts.TEXT)
            val expected = storage.canonical(server, ContractTexts.TEXT)
            expect("Reading a written resource", storage.readOf(server)) toBe expected
        },
        group.check("keeps the canonical form of every text and every text of the state exactly") { storage ->
            ContractTexts.EXACT.forEachIndexed { index, text ->
                val resource = config("exact-$index.yaml")
                storage.put(resource, text)
                val expected = storage.canonical(resource, text)
                expect("Reading the canonical form of the text $index", storage.readOf(resource)) toBe expected
                val canonical = Expect.present(storage.readOf(resource), "Reading the text $index")
                storage.put(resource, canonical.text)
                expect("Reading the canonical form written again", storage.readOf(resource)) toBe canonical
                val kept = state("exact/$index")
                storage.put(kept, text)
                expect("Reading the exact state $index", storage.readOf(kept)) toBe present(text)
            }
        },
        group.check("refuses a text larger than the most bytes to read and reads one of exactly that size") { storage ->
            val server = config(ContractTexts.SERVER)
            storage.put(server, ContractTexts.EXACT[2])
            val read = Expect.present(storage.readOf(server), "Reading a written text")
            val size = read.text
                .encodeToByteArray()
                .size
                .toLong()
            val tooLarge = storage.read(server, size - 1)
            expect("Reading a text too large", tooLarge) toBe ResourceRead.TooLarge(size)
            expect("Reading a text of the largest size", storage.read(server, size)) toBe read
        },
        group.check("keeps the areas and the directories apart") { storage ->
            storage.put(config(ContractTexts.SERVER), ContractTexts.TEXT)
            storage.put(state(ContractTexts.SERVER), ContractTexts.OTHER)
            storage.put(config(NESTED), ContractTexts.OTHER)
            val configured = storage.readOf(config(ContractTexts.SERVER))
            expect("The config", configured) toBe storage.canonical(config(ContractTexts.SERVER), ContractTexts.TEXT)
            expect("The state", storage.readOf(state(ContractTexts.SERVER))) toBe present(ContractTexts.OTHER)
            val nested = storage.readOf(config(NESTED))
            expect("The nested config", nested) toBe storage.canonical(config(NESTED), ContractTexts.OTHER)
        },
    )
}
