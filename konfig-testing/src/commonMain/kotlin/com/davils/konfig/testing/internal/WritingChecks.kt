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

import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.testing.internal.ContractTexts.canonical
import com.davils.konfig.testing.internal.ContractTexts.config
import com.davils.konfig.testing.internal.ContractTexts.present
import com.davils.konfig.testing.internal.ContractTexts.put
import com.davils.konfig.testing.internal.ContractTexts.readOf
import com.davils.konfig.testing.internal.ContractTexts.stampOf
import com.davils.konfig.testing.internal.ContractTexts.state
import com.davils.konfig.testing.storage.StorageCheck
import com.davils.konfig.testing.storage.StorageFixture

private const val JOURNAL: String = "server/journal"
private const val CONFLICTED: String = "The text after a conflict"

internal class WritingChecks(fixture: StorageFixture) {
    private val group: CheckGroup = CheckGroup("writing", fixture)

    fun checks(): List<StorageCheck> = listOf(
        group.check("creates a resource only while it is absent when asked to") { storage ->
            val server = config(ContractTexts.SERVER)
            expect("Creating", writeOf(storage, ContractTexts.TEXT, ResourceStamp.ABSENT)) toBe ResourceWrite.Written
            val existing = writeOf(storage, ContractTexts.OTHER, ResourceStamp.ABSENT)
            expect("Creating an existing resource", existing) toBe ResourceWrite.Conflict
            expect(CONFLICTED, storage.readOf(server)) toBe storage.canonical(server, ContractTexts.TEXT)
        },
        group.check("replaces a text only while it has the expected stamp") { storage ->
            val server = config(ContractTexts.SERVER)
            storage.put(server, ContractTexts.TEXT)
            val stale = ResourceStamp.of(ContractTexts.OTHER)
            expect("Writing a stale stamp", writeOf(storage, ContractTexts.OTHER, stale)) toBe ResourceWrite.Conflict
            expect(CONFLICTED, storage.readOf(server)) toBe storage.canonical(server, ContractTexts.TEXT)
            val current = storage.stampOf(server)
            expect("Writing the stamp", writeOf(storage, ContractTexts.OTHER, current)) toBe ResourceWrite.Written
            expect("The replaced text", storage.readOf(server)) toBe storage.canonical(server, ContractTexts.OTHER)
        },
        group.check("replaces a text without a stamp whatever it holds") { storage ->
            storage.put(config(ContractTexts.SERVER), ContractTexts.TEXT)
            expect("Writing without stamp", writeOf(storage, ContractTexts.OTHER, null)) toBe ResourceWrite.Written
            val server = config(ContractTexts.SERVER)
            expect("The text", storage.readOf(server)) toBe storage.canonical(server, ContractTexts.OTHER)
        },
        group.check("writes a private text to the state") { storage ->
            val journal = state(JOURNAL)
            val written = storage.write(
                resource = journal,
                text = ContractTexts.TEXT,
                ifUnchanged = null,
                isPrivate = true,
            )
            expect("Writing a private text", written) toBe ResourceWrite.Written
            expect("Reading a private text", storage.readOf(journal)) toBe present(ContractTexts.TEXT)
        },
    ) +
        deletingChecks()

    private fun deletingChecks(): List<StorageCheck> = listOf(
        group.check("deletes a resource only while it has the expected stamp") { storage ->
            val server = config(ContractTexts.SERVER)
            storage.put(server, ContractTexts.TEXT)
            val stale = ResourceStamp.of(ContractTexts.OTHER)
            expect("Deleting with a stale stamp", storage.delete(server, stale)) toBe ResourceWrite.Conflict
            expect(CONFLICTED, storage.readOf(server)) toBe storage.canonical(server, ContractTexts.TEXT)
            val current = storage.stampOf(server)
            expect("Deleting with the stamp", storage.delete(server, current)) toBe ResourceWrite.Written
            expect("Reading a deleted resource", storage.readOf(server)) toBe ResourceRead.Absent
        },
        group.check("deletes a missing resource successfully and creates it again") { storage ->
            val server = config(ContractTexts.SERVER)
            expect("Deleting a missing resource", storage.delete(server, null)) toBe ResourceWrite.Written
            storage.put(server, ContractTexts.TEXT)
            expect("Deleting without a stamp", storage.delete(server, null)) toBe ResourceWrite.Written
            expect("Creating", writeOf(storage, ContractTexts.OTHER, ResourceStamp.ABSENT)) toBe ResourceWrite.Written
            expect("The created text", storage.readOf(server)) toBe storage.canonical(server, ContractTexts.OTHER)
        },
        group.check("replaces a canonical text only with the stamp of the text it reads") { storage ->
            val server = config(ContractTexts.SERVER)
            val written = ContractTexts.EXACT[2]
            storage.put(server, written)
            val current = storage.stampOf(server)
            val raw = ResourceStamp.of(written)
            if (raw != current) {
                val stale = writeOf(storage, ContractTexts.OTHER, raw)
                expect(
                    "Writing with the stamp of the text before its canonical form",
                    stale,
                ) toBe ResourceWrite.Conflict
            }
            expect("Writing with the stamp it read", writeOf(storage, ContractTexts.OTHER, current)) toBe
                ResourceWrite.Written
        },
    )

    private suspend fun writeOf(storage: ConfigStorage, text: String, stamp: ResourceStamp?): ResourceWrite =
        storage.write(
            resource = config(ContractTexts.SERVER),
            text = text,
            ifUnchanged = stamp,
            isPrivate = false,
        )
}
