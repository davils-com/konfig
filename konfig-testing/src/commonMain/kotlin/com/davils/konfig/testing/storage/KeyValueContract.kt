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

import com.davils.konfig.testing.internal.KeyValueChecks
import com.davils.konfig.testing.internal.Locker
import com.davils.konfig.testing.internal.LockingChecks

/**
 * The contract every [com.davils.konfig.store.storage.KeyValueStore] passes, checked against fresh
 * stores of [fixture].
 *
 * Its own checks cover reading, setting and removing keys, values kept exactly up to the longest value, keys of every
 * allowed character up to the longest key, the listing of keys, exclusive locks with timeouts and idempotent releases
 * and a crash between two keys of a write of
 * [com.davils.konfig.store.storage.keyValueStorage]. It then runs the whole [StorageContract] against a
 * key-value storage over the store, so a store that passes is fit for a configuration store.
 *
 * ```
 * class MyStoreTest : FunSpec({
 *     KeyValueContract { test -> test(MyStore()) }.checks().forEach { check -> test(check.toString()) { check.run() } }
 * })
 * ```
 *
 * @param fixture creates the stores under test.
 * @param isWatched whether the watch of the storage over the store is checked: the changes another store over the
 * same data makes if [KeyValueFixture.useShared] can create one, otherwise the own changes, which a store such as
 * Web Storage does not report.
 * @param isListingLimitChecked whether the storage contract checks the limit of its listings, which writes
 * [com.davils.konfig.store.StoreLimits.MAX_LISTED_RESOURCES] resources.
 * @since 1.0.0
 */
public class KeyValueContract(
    private val fixture: KeyValueFixture,
    private val isWatched: Boolean = true,
    private val isListingLimitChecked: Boolean = true,
) {
    /**
     * Returns the checks of the contract: those of the store, then those of the storage over it.
     *
     * @return the checks, each named and independent of the others.
     * @since 1.0.0
     */
    public fun checks(): List<StorageCheck> {
        val locking = LockingChecks(group = "key-value locking") { body ->
            fixture.use { store -> body(Locker { name, timeout -> store.lock("config:$name", timeout) }) }
        }
        val storage = StorageContract(
            fixture = KeyValueStorageFixture(fixture),
            isWatched = isWatched,
            isListingLimitChecked = isListingLimitChecked,
        )
        return buildList {
            addAll(KeyValueChecks(fixture).checks())
            addAll(locking.checks())
            addAll(storage.checks())
        }
    }

    /**
     * Returns the fixture of the contract.
     *
     * @return the contract.
     * @since 1.0.0
     */
    override fun toString(): String = "KeyValueContract($fixture)"
}
