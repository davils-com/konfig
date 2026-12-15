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

@file:OptIn(DavilsInternal::class)

package com.davils.konfig.store.internal

import com.davils.kollect.core.MeterRegistry
import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.Topic
import com.davils.konfetti.core.publish.PublishResult
import com.davils.konfig.store.ConfigEvent
import com.davils.konfig.store.internal.log.LogWriter
import com.davils.konfig.store.internal.log.StoreLog
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.Guard
import com.davils.kore.core.concurrency.guard
import com.davils.kore.core.failure.isolated
import com.davils.kore.kheck.Logger

internal class StoreTelemetry(bus: EventBus?, registry: MeterRegistry?, logger: Logger, storage: String) {
    private val topic: Topic<ConfigEvent>? = bus?.let(::topicOf)
    private val meters: StoreMeters? = registry?.let { found -> StoreMeters(found, storage) }
    private val writer: LogWriter = LogWriter(logger) { count -> meters?.loggingFailed(count) }
    private val log: StoreLog = StoreLog(writer = writer, storage = storage)
    private val counts: Guard = guard()
    private var openCount: Int = 0
    private var degradedCount: Int = 0
    private var rejectedCount: Long = 0L

    val degraded: Int get() = counts.locked { degradedCount }

    fun emit(event: ConfigEvent) {
        log.observed(event)
        val target = topic?.takeIf { listened -> listened.hasConsumers } ?: return
        val result = isolated { target.offer(event) }.getOrNull()
        if (result is PublishResult.Published) return
        val rejected = counts.locked { ++rejectedCount }
        meters?.rejected(rejected)
    }

    fun opened(outcome: String) {
        meters?.opened(outcome)
    }

    fun written(cause: String, outcome: String) {
        meters?.written(cause = cause, outcome = outcome)
    }

    fun reloaded(outcome: String) {
        meters?.reloaded(outcome)
    }

    fun recovered(outcome: String) {
        meters?.recovered(outcome)
    }

    fun quarantined() {
        meters?.quarantined()
    }

    fun changeOpen(delta: Int) {
        val count = counts.locked {
            openCount += delta
            openCount
        }
        meters?.open(count)
    }

    fun changeDegraded(delta: Int) {
        val count = counts.locked {
            degradedCount += delta
            degradedCount
        }
        meters?.degraded(count)
    }

    private companion object {
        fun topicOf(bus: EventBus): Topic<ConfigEvent> {
            if (ConfigEvent.TOPIC !in bus) bus.declare(ConfigEvent.TOPIC)
            return bus[ConfigEvent.TOPIC]
        }
    }
}
