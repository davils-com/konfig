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

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.declare.FamilyBuilder
import com.davils.kollect.core.meter.Counter
import com.davils.kollect.core.meter.Gauge

private const val STORAGE: String = "storage"
private const val OUTCOME: String = "outcome"
private const val CAUSE: String = "cause"

internal class StoreMeters(registry: MeterRegistry, private val storage: String) {
    private val opens: Family<Counter> = counterOf(
        registry = registry,
        metric = "konfig.opens",
        text = "The openings of configurations, by storage and outcome.",
    ) { labelKeys(STORAGE, OUTCOME) }
    private val writes: Family<Counter> = counterOf(
        registry = registry,
        metric = "konfig.writes",
        text = "The writes of configurations, by storage, cause and outcome.",
    ) { labelKeys(STORAGE, CAUSE, OUTCOME) }
    private val reloads: Family<Counter> = counterOf(
        registry = registry,
        metric = "konfig.reloads",
        text = "The reloads of configurations, by storage and outcome.",
    ) { labelKeys(STORAGE, OUTCOME) }
    private val recoveries: Family<Counter> = counterOf(
        registry = registry,
        metric = "konfig.recoveries",
        text = "The journals of interrupted writes that were settled, by storage and outcome.",
    ) { labelKeys(STORAGE, OUTCOME) }
    private val quarantines: Family<Counter> = counterOf(
        registry = registry,
        metric = "konfig.quarantines",
        text = "The corrupt resources, manifests and journals that were set aside, by storage.",
    ) { labelKeys(STORAGE) }
    private val open: Gauge = gaugeOf(
        registry = registry,
        metric = "konfig.open",
        text = "The open configurations.",
    )
    private val degraded: Gauge = gaugeOf(
        registry = registry,
        metric = "konfig.degraded",
        text = "The open configurations whose last reload failed.",
    )
    private val rejected: Gauge = gaugeOf(
        registry = registry,
        metric = "konfig.rejected_events",
        text = "The events of configurations that their event bus did not take.",
    )
    private val loggingFailures: Gauge = gaugeOf(
        registry = registry,
        metric = "konfig.logging_failures",
        text = "The log records of configurations that their logger failed to write.",
    )

    fun opened(outcome: String) {
        opens.with(storage, outcome).increment()
    }

    fun written(cause: String, outcome: String) {
        writes.with(storage, cause, outcome).increment()
    }

    fun reloaded(outcome: String) {
        reloads.with(storage, outcome).increment()
    }

    fun recovered(outcome: String) {
        recoveries.with(storage, outcome).increment()
    }

    fun quarantined() {
        quarantines.with(storage).increment()
    }

    fun open(count: Int) {
        open.set(count.toDouble())
    }

    fun degraded(count: Int) {
        degraded.set(count.toDouble())
    }

    fun rejected(count: Long) {
        rejected.set(count.toDouble())
    }

    fun loggingFailed(count: Long) {
        loggingFailures.set(count.toDouble())
    }

    private companion object {
        fun counterOf(
            registry: MeterRegistry,
            metric: String,
            text: String,
            labels: FamilyBuilder.() -> Unit,
        ): Family<Counter> {
            val registration = registry.counter(metric) {
                description = text
                labels()
            }
            return registration.family
        }

        fun gaugeOf(registry: MeterRegistry, metric: String, text: String): Gauge {
            val registration = registry.gauge(metric) { description = text }
            return registration.family.with()
        }
    }
}
