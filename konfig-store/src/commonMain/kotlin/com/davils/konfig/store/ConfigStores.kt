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

package com.davils.konfig.store

import kotlinx.coroutines.CoroutineScope

/**
 * Creates a store of configurations.
 *
 * ```kotlin
 * val store = configStore(scope) {
 *     storage = fileStorage(fileSystem, root = Path.parse("config://"), state = Path.parse("state://configuration"))
 *     secrets { resolver(environmentSecrets()) }
 * }
 * when (val opening = store.open(server)) {
 *     is Opening.Opened -> opening.config.value.collect { value -> apply(value) }
 *     is Opening.Invalid, is Opening.Corrupt, is Opening.TooNew, is Opening.Unavailable -> refuse(opening)
 * }
 * ```
 *
 * Creating a store touches no storage; [ConfigStore.open] reads it.
 *
 * @param scope the scope whose children run the work of the store, such as watching and coalesced writes.
 * @param block declares the storage, the secrets, the history and the telemetry.
 * @return the store.
 * @throws com.davils.kore.core.validation.report.ValidationException if the declaration breaks a rule, with the
 * codes of [StoreViolationCodes].
 * @since 1.0.0
 */
public fun configStore(scope: CoroutineScope, block: ConfigStoreBuilder.() -> Unit): ConfigStore {
    val builder = ConfigStoreBuilder(scope)
    builder.block()
    return ConfigStore(builder.build())
}
