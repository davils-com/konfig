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

package com.davils.konfig.store.internal.log

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.Guard
import com.davils.kore.core.concurrency.guard
import com.davils.kore.core.failure.isolated
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.log
import com.davils.kore.kheck.record.LogEventBuilder

private const val CHILD: String = "store"

internal class LogWriter(root: Logger, private val reported: (Long) -> Unit) {
    private val counts: Guard = guard()
    private var failures: Long = 0L

    val logger: Logger = isolated { root.child(CHILD) }.getOrElse {
        failed()
        Logger.None
    }

    val failureCount: Long get() = counts.locked { failures }

    inline fun write(level: LogLevel, crossinline event: LogEventBuilder.() -> String) {
        isolated { logger.log(level, event) }.onFailure { failed() }
    }

    fun failed() {
        val count = counts.locked { ++failures }
        reported(count)
    }
}
