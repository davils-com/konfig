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
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.testing.ContractViolation
import com.davils.konfig.testing.internal.ContractStores.settings
import com.davils.konfig.testing.internal.ContractStores.withStore
import com.davils.konfig.testing.internal.ContractTexts.config
import com.davils.konfig.testing.internal.ContractTexts.put
import com.davils.konfig.testing.internal.ContractTexts.readOf
import com.davils.konfig.testing.internal.ContractTexts.state
import com.davils.konfig.testing.storage.StorageCrash

private const val OLD_HOST: String = "old.example"
private const val NEW_PORT: Int = 2

internal object CrashScenario {
    const val NEW_HOST: String = "new.example"

    val BASE: Resource = config("base.yaml")

    val ROOT: Resource = config("${ContractSettings.ID}.yaml")

    val JOURNAL: Resource = state("${ContractSettings.ID}/journal")

    val OLD: ContractSettings = ContractSettings(host = OLD_HOST, port = 1)

    val NEW: ContractSettings = ContractSettings(host = NEW_HOST, port = NEW_PORT)

    val OUTCOMES: Set<Pair<String, Int>> = setOf(OLD.facts, NEW.facts)

    suspend fun seeded(storage: ConfigStorage) {
        storage.put(ROOT, listOf($$"$include:", "  - ${BASE.name}", "host: $OLD_HOST", "").joinToString("\n"))
        storage.put(BASE, "port: 1\n")
    }

    suspend fun written(storage: ConfigStorage) {
        withStore(storage) { store ->
            val settings = store.settings()
            expect("The value before a write", settings.value.value.facts) toBe OLD.facts
            val result = settings.update { NEW }
            Expect.applied(result, "A write")
        }
    }

    suspend fun crashed(write: suspend () -> Unit) {
        val isCrashed = try {
            write()
            false
        } catch (_: StorageCrash) {
            true
        }
        if (!isCrashed) throw ContractViolation("A write should crash with the storage, but did not")
    }

    suspend fun recovered(storage: ConfigStorage): Pair<String, Int> {
        var value = OLD
        withStore(storage) { store ->
            val settings = store.settings()
            value = settings.value.value
            Expect.isTrue(value.facts in OUTCOMES, "The value after a crash should be the old or the new one")
            expect("The journal after a recovery", storage.readOf(JOURNAL)) toBe ResourceRead.Absent
            val result = settings.update { found -> ContractSettings(host = found.host, port = NEW_PORT + 1) }
            Expect.applied(result, "A write after a recovery")
        }
        return value.facts
    }

    suspend fun textOf(storage: ConfigStorage, resource: Resource): String {
        val read = Expect.present(storage.readOf(resource), "Reading $resource")
        return read.text
    }
}
