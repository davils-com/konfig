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
import com.davils.konfig.store.storage.memoryStorage

/**
 * The fixture of a fresh [memoryStorage] per check; it runs the contract against the storage in memory of the store.
 *
 * @since 1.0.0
 */
public object MemoryStorageFixture : StorageFixture {
    /**
     * Passes a new storage in memory to [test].
     *
     * @param test the test.
     * @since 1.0.0
     */
    override suspend fun use(test: suspend (ConfigStorage) -> Unit) {
        test(memoryStorage())
    }

    /**
     * Passes one new storage in memory to [test] as both the watching and the writing one, since it reports
     * every change.
     *
     * @param test the test.
     * @return `true`.
     * @since 1.0.0
     */
    override suspend fun useShared(test: suspend (ConfigStorage, ConfigStorage) -> Unit): Boolean {
        val storage = memoryStorage()
        test(storage, storage)
        return true
    }

    /**
     * Returns the name of the fixture.
     *
     * @return the fixture.
     * @since 1.0.0
     */
    override fun toString(): String = "MemoryStorageFixture"
}
