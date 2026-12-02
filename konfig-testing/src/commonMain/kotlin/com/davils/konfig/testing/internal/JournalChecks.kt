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

import com.davils.konfig.store.Config
import com.davils.konfig.store.ConfigResult
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.testing.internal.ContractStores.settings
import com.davils.konfig.testing.internal.ContractStores.withStore
import com.davils.konfig.testing.internal.ContractTexts.readOf
import com.davils.konfig.testing.internal.ContractTexts.state
import com.davils.konfig.testing.storage.StorageCheck
import com.davils.konfig.testing.storage.StorageFixture
import com.davils.konfig.testing.storage.faultyStorage
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val GROUP: String = "journal"
private const val ROUNDS: Int = 5
private const val BASE_PORT: Int = 1_000
private const val MAX_ATTEMPTS: Int = 100

internal class JournalChecks(private val fixture: StorageFixture) {
    private val group: CheckGroup = CheckGroup(GROUP, fixture)

    fun checks(): List<StorageCheck> = listOf(
        group.check("commits a write of two resources of a store") { storage ->
            CrashScenario.seeded(storage)
            CrashScenario.written(storage)
            val base = CrashScenario.textOf(storage, CrashScenario.BASE)
            Expect.isTrue(base.contains("port: ${CrashScenario.NEW.port}"), "The base should hold the new port")
            val root = CrashScenario.textOf(storage, CrashScenario.ROOT)
            Expect.isTrue(root.contains(CrashScenario.NEW_HOST), "The root should hold the new host")
            expect("The journal after a commit", storage.readOf(CrashScenario.JOURNAL)) toBe ResourceRead.Absent
        },
        StorageCheck(group = GROUP, name = "leaves the old or the new texts after a crash at every step") {
            crashedAtEveryStep()
        },
        group.sharedCheck("rolls back no write of another store on the same storage") { first, second ->
            raced(first, second)
        },
        group.check("fails a write while another holder keeps the lock of the state") { storage ->
            CrashScenario.seeded(storage)
            withStore(storage, block = { lockTimeout = ContractTexts.SHORT }) { store ->
                val settings = store.settings()
                val lock = state("${ContractSettings.ID}/lock")
                val held = Expect.locked(storage.lock(lock, ContractTexts.LONG), "Taking the lock of the state")
                val result = try {
                    settings.update { CrashScenario.NEW }
                } finally {
                    withContext(NonCancellable) { held.release() }
                }
                val failure = Expect.failed(result, "A write without the lock")
                expect("The failure of a write without the lock", failure) toBe StorageFailure.Locked
                expect(
                    "The value after a write without the lock",
                    settings.value.value.facts,
                ) toBe CrashScenario.OLD.facts
            }
        },
    )

    private suspend fun crashedAtEveryStep() {
        var steps = 0
        fixture.use { storage ->
            CrashScenario.seeded(storage)
            val counting = faultyStorage(storage)
            CrashScenario.written(counting)
            steps = counting.mutations
        }
        val outcomes = mutableSetOf<Pair<String, Int>>()
        repeat(steps) { step ->
            fixture.use { storage ->
                CrashScenario.seeded(storage)
                CrashScenario.crashed { CrashScenario.written(faultyStorage(storage) { crashAfter = step }) }
                outcomes += CrashScenario.recovered(storage)
            }
        }
        expect("The values recovered after a crash at every step", outcomes.toSet()) toBe CrashScenario.OUTCOMES
    }

    private suspend fun raced(first: ConfigStorage, second: ConfigStorage) {
        withStore(first) { one ->
            withStore(second) { two ->
                val ports = one.settings()
                val hosts = two.settings()
                coroutineScope {
                    launch {
                        repeat(
                            ROUNDS,
                        ) { round -> applied(ports) { found -> withPort(found, BASE_PORT + round) } }
                    }
                    launch { repeat(ROUNDS) { round -> applied(hosts) { found -> withHost(found, "host-$round") } } }
                }
                ports.reload()
                val expected = ContractSettings(host = "host-${ROUNDS - 1}", port = BASE_PORT + ROUNDS - 1)
                expect("The value after two stores wrote at the same time", ports.value.value.facts) toBe expected.facts
                expect("The snapshots after two stores wrote", ports.history().size) toBe ROUNDS * 2
            }
        }
    }

    private fun withPort(settings: ContractSettings, port: Int): ContractSettings =
        ContractSettings(host = settings.host, port = port)

    private fun withHost(settings: ContractSettings, host: String): ContractSettings =
        ContractSettings(host = host, port = settings.port)

    private suspend fun applied(config: Config<ContractSettings>, transform: (ContractSettings) -> ContractSettings) {
        var result: ConfigResult = ConfigResult.Unchanged
        repeat(MAX_ATTEMPTS) {
            if (result !is ConfigResult.Applied) result = config.update(transform = transform)
        }
        Expect.applied(result, "A write in the end")
    }
}
