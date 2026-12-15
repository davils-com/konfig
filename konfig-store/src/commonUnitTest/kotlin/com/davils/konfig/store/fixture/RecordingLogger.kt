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

import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.LoggerName
import com.davils.kore.kheck.record.LogEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

internal const val ROOT_LOGGER: String = "app"

internal class RecordingLogger private constructor(
    override val name: LoggerName,
    private val threshold: LogLevel,
    private val journal: MutableStateFlow<List<LoggedRecord>>,
    private val failure: (() -> Throwable)?,
) : Logger {
    val records: List<LoggedRecord> get() = journal.value

    val messages: List<String> get() = records.map { record -> record.message }

    constructor(threshold: LogLevel = LogLevel.Trace, failure: (() -> Throwable)? = null) : this(
        name = LoggerName(ROOT_LOGGER),
        threshold = threshold,
        journal = MutableStateFlow(emptyList()),
        failure = failure,
    )

    override fun isEnabled(level: LogLevel): Boolean = level.isAtLeast(threshold)

    override fun emit(level: LogLevel, event: LogEvent) {
        failure?.let { failed -> throw failed() }
        journal.update { recorded -> recorded + LoggedRecord(level = level, logger = name.value, event = event) }
    }

    override fun child(name: String): Logger = RecordingLogger(
        name = this.name.child(name),
        threshold = threshold,
        journal = journal,
        failure = failure,
    )
}
