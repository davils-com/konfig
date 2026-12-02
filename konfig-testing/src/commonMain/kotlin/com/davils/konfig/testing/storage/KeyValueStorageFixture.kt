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

import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.KeyValueStorageBuilder
import com.davils.konfig.store.storage.keyValueStorage

/**
 * The fixture of a [keyValueStorage] over a fresh key-value store of [fixture] per check; it runs the storage
 * contract against the generations of [keyValueStorage] on that store.
 *
 * @param fixture creates the key-value stores.
 * @param block configures every storage, such as its prefix.
 * @since 1.0.0
 */
public class KeyValueStorageFixture(
    private val fixture: KeyValueFixture = MemoryKeyValueFixture,
    private val block: KeyValueStorageBuilder.() -> Unit = {},
) : StorageFixture {
    /**
     * Passes a new storage over a new key-value store of the fixture to [test].
     *
     * @param test the test.
     * @throws com.davils.kore.core.validation.report.ValidationException if the configuration of the storage is
     * invalid.
     * @since 1.0.0
     */
    override suspend fun use(test: suspend (ConfigStorage) -> Unit) {
        fixture.use { store -> test(keyValueStorage(store, block)) }
    }

    /**
     * Passes two storages over the two stores the fixture of the key-value stores shares to [test].
     *
     * @param test the test, given the watching and the writing storage.
     * @return whether the fixture of the key-value stores can share a store.
     * @since 1.0.0
     */
    override suspend fun useShared(test: suspend (ConfigStorage, ConfigStorage) -> Unit): Boolean =
        fixture.useShared { first, second -> test(keyValueStorage(first, block), keyValueStorage(second, block)) }

    /**
     * Returns the fixture of the key-value stores.
     *
     * @return the fixture.
     * @since 1.0.0
     */
    override fun toString(): String = "KeyValueStorageFixture($fixture)"
}
