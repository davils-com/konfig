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

import com.davils.konfig.store.storage.KeyValueStore

/**
 * Creates the key-value store under test for a [KeyValueContract].
 *
 * Every check asks for a fresh store that holds no key, passes it to the test and lets the fixture clean up when the
 * test is done.
 *
 * @since 1.0.0
 */
public fun interface KeyValueFixture {
    /**
     * Passes a new, empty store to [test] and cleans up after it, also when it fails.
     *
     * @param test the test.
     * @since 1.0.0
     */
    public suspend fun use(test: suspend (KeyValueStore) -> Unit)

    /**
     * Passes two new, empty stores over the same data to [test], as two tabs or processes would see it, and cleans up
     * after them; the changes made through the second one are foreign to the first.
     *
     * The default cannot and returns `false` without calling [test].
     *
     * @param test the test, given the watching and the writing store.
     * @return whether the fixture ran [test].
     * @since 1.0.0
     */
    public suspend fun useShared(test: suspend (KeyValueStore, KeyValueStore) -> Unit): Boolean = false
}
