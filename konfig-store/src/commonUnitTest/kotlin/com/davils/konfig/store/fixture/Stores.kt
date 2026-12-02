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

package com.davils.konfig.store.fixture

import com.davils.konfig.store.ConfigStore
import com.davils.konfig.store.ConfigStoreBuilder
import com.davils.konfig.store.OpeningBuilder
import com.davils.konfig.store.OpeningOptions
import com.davils.konfig.store.configStore
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.kore.testing.TestClock
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext

internal suspend fun withStore(
    storage: ConfigStorage,
    block: ConfigStoreBuilder.() -> Unit = {},
    test: suspend (ConfigStore) -> Unit,
) {
    val scope = CoroutineScope(currentCoroutineContext() + Job())
    val store = configStore(scope) {
        this.storage = storage
        clock = TestClock()
        block()
    }
    try {
        test(store)
    } finally {
        withContext(NonCancellable) { store.close() }
        scope.cancel()
    }
}

internal fun optionsOf(block: OpeningBuilder.() -> Unit): OpeningOptions {
    val builder = OpeningBuilder("server")
    builder.block()
    return builder.build()
}

internal suspend fun <T> Flow<T>.firstOf(count: Int): List<T> = take(count).toList()

internal suspend fun released(locking: ResourceLocking) {
    val locked = locking.shouldBeInstanceOf<ResourceLocking.Locked>()
    locked.lock.release()
}

internal suspend fun <T> inRealTime(
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    block: suspend CoroutineScope.() -> T,
): T = withContext(dispatcher, block)
