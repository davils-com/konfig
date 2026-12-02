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
import com.davils.konfig.store.ConfigStore
import com.davils.konfig.store.ConfigStoreBuilder
import com.davils.konfig.store.Opening
import com.davils.konfig.store.configStore
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.testing.ContractViolation
import com.davils.kore.testing.TestClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

internal object ContractStores {
    suspend fun withStore(
        storage: ConfigStorage,
        block: ConfigStoreBuilder.() -> Unit = {},
        test: suspend (ConfigStore) -> Unit,
    ) {
        val scope = CoroutineScope(currentCoroutineContext() + Job())
        val store = configStore(scope) {
            this.storage = storage
            clock = TestClock()
            isWatching = false
            block()
        }
        try {
            test(store)
        } finally {
            withContext(NonCancellable) { store.close() }
            scope.cancel()
        }
    }

    suspend fun ConfigStore.settings(): Config<ContractSettings> {
        val opening = open(ContractSettings.DEFINITION, ContractSettings.DEFAULTS)
        val opened = opening as? Opening.Opened ?: throw ContractViolation(
            "Opening a store should succeed, not $opening",
        )
        return opened.config
    }
}
