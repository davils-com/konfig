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

/**
 * Creates the storage under test for a [StorageContract].
 *
 * Every check asks for a fresh storage that holds nothing, passes it to the test and lets the fixture clean up when
 * the test is done, so a fixture of a disk creates a fresh directory per call and closes what it opened afterwards.
 *
 * @since 1.0.0
 */
public fun interface StorageFixture {
    /**
     * Passes a new, empty storage to [test] and cleans up after it, also when it fails.
     *
     * @param test the test.
     * @since 1.0.0
     */
    public suspend fun use(test: suspend (ConfigStorage) -> Unit)

    /**
     * Passes two new, empty storages over the same place to [test], as two processes would open it, and cleans up
     * after them; the second one is the foreign writer whose changes the first one watches and races with.
     *
     * The default cannot and returns `false` without calling [test]; the contract then checks the watch with the own
     * writes of one storage and races two stores on one storage.
     *
     * @param test the test, given the watching and the writing storage.
     * @return whether the fixture ran [test].
     * @since 1.0.0
     */
    public suspend fun useShared(test: suspend (ConfigStorage, ConfigStorage) -> Unit): Boolean = false
}
