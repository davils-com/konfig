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

package com.davils.konfig.store.internal

import com.davils.konfig.store.Coalescing
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.withTimeoutOrNull

internal class WriteScheduler(private val coalescing: Coalescing) {
    private val signals: Channel<Unit> = Channel(Channel.CONFLATED)

    fun signal() {
        signals.trySend(Unit)
    }

    fun close() {
        signals.close()
    }

    suspend fun run(flush: suspend () -> Unit) {
        signals.consumeEach {
            withTimeoutOrNull(coalescing.maxDelay) { quiet() }
            flush()
        }
    }

    private suspend fun quiet() {
        var isQuiet = false
        while (!isQuiet) {
            val next = withTimeoutOrNull(coalescing.debounce) { signals.receiveCatching() }
            isQuiet = next?.isSuccess != true
        }
    }
}
