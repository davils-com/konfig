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

import com.davils.konfetti.core.EventBus
import com.davils.konfetti.testing.EventRecorder
import com.davils.konfig.store.ConfigEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

private const val POLL: Long = 10L

internal fun recorderOf(bus: EventBus): EventRecorder<ConfigEvent> {
    val recorder = EventRecorder<ConfigEvent>()
    bus.declare(ConfigEvent.TOPIC)
    bus[ConfigEvent.TOPIC].consume("recorder") { handle(recorder::record) }
    return recorder
}

internal suspend fun EventRecorder<ConfigEvent>.awaited(predicate: (ConfigEvent) -> Boolean): ConfigEvent =
    withTimeout(1.minutes) {
        var found = payloads.firstOrNull(predicate)
        while (found == null) {
            delay(POLL.milliseconds)
            found = payloads.firstOrNull(predicate)
        }
        found
    }
