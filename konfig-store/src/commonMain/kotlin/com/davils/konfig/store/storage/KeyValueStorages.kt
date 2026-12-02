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

package com.davils.konfig.store.storage

import com.davils.katalog.web.WebStorage
import com.davils.konfig.store.internal.KeyValueStorage
import com.davils.konfig.store.internal.WebStorageValues

/**
 * Creates a storage over a key-value store such as Web Storage.
 *
 * ```kotlin
 * val storage = keyValueStorage(webStorageValues(webStorage(WebStorageArea.Local) { prefix = "inventory." }))
 * ```
 *
 * A configuration text is kept as one key per value, under `<prefix>c:<resource>:g:<generation>:<pointer>`, each
 * holding the canonical YAML of its value, so that the values are visible one by one, with the order of the keys in
 * index keys `<prefix>c:<resource>:i:<generation>:<n>`. Such a text is kept in its canonical form: a read returns
 * the same values in the same order, but no comments and no layout of the text written, and its stamp is always
 * [ResourceStamp.of] the text returned; [ConfigStorage.canonicalOf] tells that form in advance, and a write records
 * its stamp. A text that is no mapping, and every record of the state, is kept exactly in chunks instead.
 *
 * A write is atomic across all its keys through generations: the storage writes every key under a new generation,
 * then switches the head key `<prefix>c:<resource>:h` to it in one step, so that no reader, in no tab, ever sees a
 * part of a write; a reader that misses a key reads again. A write touches only the keys of its own resource: it
 * removes an earlier generation once it is older than the grace, keeping at most
 * [com.davils.konfig.store.StoreLimits.MAX_RETIRED_GENERATIONS] younger ones for readers still reading
 * them. A write that fails, such as on a full quota, removes the keys it wrote and leaves the old generation in
 * place. Keys left by a write that never finished are removed by a sweep over every key, which runs on the first
 * write of the storage and then at most once per grace.
 *
 * @param store the key-value store.
 * @param block declares the prefix and the limits.
 * @return the storage.
 * @throws com.davils.kore.core.validation.report.ValidationException if a declaration breaks a rule.
 * @since 1.0.0
 */
public fun keyValueStorage(store: KeyValueStore, block: KeyValueStorageBuilder.() -> Unit = {}): ConfigStorage {
    val builder = KeyValueStorageBuilder()
    builder.block()
    return KeyValueStorage(store, builder.build())
}

/**
 * Adapts [storage] of katalog-web as a [KeyValueStore]: a full quota is [StorageFailure.QuotaExceeded], a
 * runtime without Web Storage [StorageFailure.Unavailable], the `storage` events of other tabs are its changes, and
 * its locks are Web Locks of the origin where the runtime has them and locks within this context otherwise.
 *
 * Web Storage keeps its values in plain form for every script of the origin; a configuration kept there holds no
 * secret in plain text.
 *
 * @param storage the Web Storage area.
 * @return the store.
 * @since 1.0.0
 */
public fun webStorageValues(storage: WebStorage): KeyValueStore = WebStorageValues(storage)
