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

/**
 * An operation of a [com.davils.konfig.store.storage.ConfigStorage] that a [FaultyStorage] counts and
 * can fail.
 *
 * @since 1.0.0
 */
public enum class StorageOperation {
    /**
     * [com.davils.konfig.store.storage.ConfigStorage.read].
     *
     * @since 1.0.0
     */
    Read,

    /**
     * [com.davils.konfig.store.storage.ConfigStorage.write].
     *
     * @since 1.0.0
     */
    Write,

    /**
     * [com.davils.konfig.store.storage.ConfigStorage.delete].
     *
     * @since 1.0.0
     */
    Delete,

    /**
     * [com.davils.konfig.store.storage.ConfigStorage.list].
     *
     * @since 1.0.0
     */
    List,

    /**
     * [com.davils.konfig.store.storage.ConfigStorage.lock].
     *
     * @since 1.0.0
     */
    Lock,
}
