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

package com.davils.konfig.store.internal.log

import com.davils.konfig.store.fixture.DisabledLogger
import com.davils.konfig.store.fixture.EVERY_EVENT
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import java.lang.management.ManagementFactory
import com.sun.management.ThreadMXBean as AllocationBean

private const val WARM_UP: Int = 20_000
private const val CALLS: Int = 200_000
private const val BUDGET_BYTES: Long = 64L * 1024L

private fun allocatedBy(run: (Int) -> Unit): Long {
    val bean = ManagementFactory.getThreadMXBean() as AllocationBean
    val thread = Thread.currentThread().threadId()
    run(WARM_UP)
    val before = bean.getThreadAllocatedBytes(thread)
    run(CALLS)
    return bean.getThreadAllocatedBytes(thread) - before
}

class LoggingCostTest : FunSpec({
    test("a disabled level costs one level check per record and allocates nothing") {
        val logger = DisabledLogger()
        val writer = LogWriter(logger) { _ -> }
        val log = StoreLog(writer = writer, storage = "memory")
        val events = EVERY_EVENT.toTypedArray()
        val run = { calls: Int ->
            repeat(calls) {
                for (event in events) log.observed(event)
            }
        }
        val allocated = allocatedBy { calls ->
            logger.checks = 0L
            run(calls)
        }

        logger.checks shouldBe CALLS * events.size.toLong()
        allocated shouldBeLessThan BUDGET_BYTES
        writer.failureCount shouldBe 0L
    }
})
