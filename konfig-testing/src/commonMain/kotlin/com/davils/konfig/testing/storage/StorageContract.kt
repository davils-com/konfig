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

import com.davils.konfig.testing.internal.ContractTexts
import com.davils.konfig.testing.internal.JournalChecks
import com.davils.konfig.testing.internal.ListingChecks
import com.davils.konfig.testing.internal.Locker
import com.davils.konfig.testing.internal.LockingChecks
import com.davils.konfig.testing.internal.ReadingChecks
import com.davils.konfig.testing.internal.WatchingChecks
import com.davils.konfig.testing.internal.WritingChecks

/**
 * The contract every [com.davils.konfig.store.storage.ConfigStorage] passes: the promises a
 * configuration store builds its crash safety on, checked against fresh storages of [fixture].
 *
 * Its checks cover reading: a configuration text comes back as `canonicalOf` the written text, with the stamp of
 * the text it returns and a size limit on that text, and a text of the state comes back exactly. They cover writing
 * and deleting with and without stamps, where only the stamp of the text read is current, the separate areas and
 * directories, listing and its limit, exclusive locks with timeouts and idempotent releases, the watch of the
 * configuration and, through a configuration store, the atomic commit of a write of two resources, a crash after
 * every step of the journal with its recovery, two stores writing the same place at once and a write that waits in
 * vain for the lock of the state. A storage that holds the contract is fit for a store; one that can only be read is
 * out of its scope.
 *
 * The watch and the race of two stores use two storages over the same place when [StorageFixture.useShared] can
 * create them: the watch then has to report the writes of the other one. Otherwise they use one storage, whose watch
 * then has to report its own writes.
 *
 * Run every check as a test of its own, on the JVM and on Wasm alike:
 * ```
 * class MyStorageTest : FunSpec({
 *     StorageContract(MyStorageFixture).checks().forEach { check -> test(check.toString()) { check.run() } }
 * })
 * ```
 * A check waits at most 10 seconds for a lock, a change or a waiter, so it runs under virtual time and in real time.
 *
 * @param fixture creates the storages under test.
 * @param isWatched whether the watch is checked: the writes of another storage over the same place, or, if the
 * fixture cannot share one, the own writes of the storage.
 * @param isListingLimitChecked whether the listing of more than
 * [com.davils.konfig.store.StoreLimits.MAX_LISTED_RESOURCES] resources is checked, which writes that many.
 * @since 1.0.0
 */
public class StorageContract(
    private val fixture: StorageFixture,
    private val isWatched: Boolean = true,
    private val isListingLimitChecked: Boolean = true,
) {
    /**
     * Returns the checks of the contract.
     *
     * @return the checks, each named and independent of the others.
     * @since 1.0.0
     */
    public fun checks(): List<StorageCheck> {
        val checks = mutableListOf<StorageCheck>()
        checks += ReadingChecks(fixture).checks()
        checks += WritingChecks(fixture).checks()
        checks += ListingChecks(fixture, isListingLimitChecked).checks()
        checks += LockingChecks(group = "locking") { body ->
            fixture.use { storage ->
                body(Locker { name, timeout -> storage.lock(ContractTexts.config("$name.yaml"), timeout) })
            }
        }.checks()
        if (isWatched) checks += WatchingChecks(fixture).checks()
        checks += JournalChecks(fixture).checks()
        return checks.toList()
    }

    /**
     * Returns the fixture of the contract.
     *
     * @return the contract.
     * @since 1.0.0
     */
    override fun toString(): String = "StorageContract($fixture)"
}
