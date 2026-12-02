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

import com.davils.knot.shutdown.shutdown
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.health.HealthStatus
import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.name.MetricName
import com.davils.kollect.core.snapshot.GaugePoint
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.konfetti.testing.EventRecorder
import com.davils.konfetti.testing.testEventBus
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.memoryStorage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.minutes

private const val BROKEN: String = "port: [broken\n"

private const val SERVER_YAML: String = "server.yaml"
private const val MEMORY: String = "memory"
private const val OK: String = "ok"

private fun MeterRegistry.valueOf(name: String, labels: List<String>): Double? {
    val family = snapshot().family(MetricName.of(name)) ?: return null
    val point = family.points.firstOrNull { found -> found.labels.values == labels }
    return (point as? SumPoint)?.value ?: (point as? GaugePoint)?.value
}

class TelemetryTest : FunSpec({
    coroutineTestScope = true

    context("events") {
        test("reach the topic of the event bus and show no value") {
            val scope = CoroutineScope(currentCoroutineContext() + Job())
            val bus = testEventBus(scope)
            val recorder = EventRecorder<ConfigEvent>()
            bus.declare(ConfigEvent.TOPIC)
            bus[ConfigEvent.TOPIC].consume("recorder") { handle(recorder::record) }
            val storage = memoryStorage()
            withStore(storage, block = {
                events = bus
                isWatching = false
            }) { store ->
                store.opened(SERVER).apply {
                    update { server -> server.copy(port = 2) }
                    storage.put(config(SERVER_YAML), linesOf("port: 3"))
                    reload()
                    rollback()
                    storage.put(config(SERVER_YAML), BROKEN)
                    reload()
                }
                storage.put(config("other.yaml"), BROKEN)
                store.open(SERVER) { scope(ConfigScope.User, "other.yaml") }
            }
            val names = withTimeout(1.minutes) { recorder.awaitCount(EVENT_COUNT) }.map { envelope ->
                envelope.payload::class.simpleName
            }
            names shouldContainAll listOf(
                "Opened",
                "Written",
                "Reloaded",
                "ReloadFailed",
                "Restored",
                "Closed",
                "OpenFailed",
            )
            recorder.payloads.forEach { event ->
                event.definition shouldBe "server"
                event.toString() shouldContain "server"
            }
            scope.cancel()
        }
    }

    context("meters and health") {
        test("count openings, writes and reloads and track the open and degraded configurations") {
            val registry = meterRegistry()
            val storage = memoryStorage()
            withStore(storage, block = {
                meters = registry
                isWatching = false
            }) { store ->
                val config = store.opened(SERVER)
                config.update { server -> server.copy(port = 2) }
                storage.put(config(SERVER_YAML), BROKEN)
                config.reload()
                registry.valueOf("konfig.opens", listOf(MEMORY, "Opened")) shouldBe 1.0
                registry.valueOf("konfig.writes", listOf(MEMORY, "Updated", OK)) shouldBe 1.0
                registry.valueOf("konfig.reloads", listOf(MEMORY, "Corrupt")) shouldBe 1.0
                registry.valueOf("konfig.open", emptyList()) shouldBe 1.0
                registry.valueOf("konfig.degraded", emptyList()) shouldBe 1.0
                store.check().status shouldBe HealthStatus.Degraded
                config.close()
                registry.valueOf("konfig.degraded", emptyList()) shouldBe 0.0
                registry.valueOf("konfig.open", emptyList()) shouldBe 0.0
            }
        }

        test("report a closed store as down") {
            withStore(memoryStorage()) { store ->
                store.check().status shouldBe HealthStatus.Up
                store.close()
                store.check().status shouldBe HealthStatus.Down
                store.isClosed shouldBe true
                store.open(SERVER).toString() shouldContain "Unavailable"
            }
        }
    }

    context("a shutdown") {
        test("closes the store in the stop phase") {
            withStore(memoryStorage()) { store ->
                val config = store.opened(SERVER)
                val stopping = shutdown(this) { configStore(store) }
                stopping.initiate().isClean shouldBe true
                store.isClosed shouldBe true
                config.isClosed shouldBe true
            }
        }
    }
})

private const val EVENT_COUNT: Int = 8
