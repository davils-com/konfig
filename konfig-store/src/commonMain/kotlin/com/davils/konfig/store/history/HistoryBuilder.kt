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

package com.davils.konfig.store.history

import com.davils.konfig.store.StoreLimits
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

private val DEFAULT_MAX_AGE: Duration = 30.days
private val DEFAULT_GRACE: Duration = 1.hours

/**
 * Declares how a store keeps the history of its configurations.
 *
 * Before every write the store keeps the texts the write replaces as a snapshot, so that the write can be rolled
 * back and restored. A snapshot with a label, taken by a backup, is kept until the history holds more than
 * [maxEntries]; one without a label also goes once it is older than [maxAge] or the history holds more than
 * [maxSize] bytes. A builder is used once and is not safe to share between threads.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class HistoryBuilder internal constructor() : ValidatingBuilder<HistoryPolicy>() {
    /**
     * Whether snapshots are kept; `true` by default. Without, writes stay crash-safe but cannot be rolled back.
     *
     * @since 1.0.0
     */
    public var isEnabled: Boolean = true

    /**
     * The most snapshots of one configuration, from 1 to [StoreLimits.HARD_HISTORY_ENTRIES];
     * [StoreLimits.MAX_HISTORY_ENTRIES] by default.
     *
     * @since 1.0.0
     */
    public var maxEntries: Int = StoreLimits.MAX_HISTORY_ENTRIES

    /**
     * The most bytes of the texts the snapshots of one configuration keep, from 1 to
     * [StoreLimits.HARD_HISTORY_SIZE]; [StoreLimits.MAX_HISTORY_SIZE] by default.
     *
     * @since 1.0.0
     */
    public var maxSize: Long = StoreLimits.MAX_HISTORY_SIZE

    /**
     * How long a snapshot without a label is kept, positive; 30 days by default.
     *
     * @since 1.0.0
     */
    public var maxAge: Duration = DEFAULT_MAX_AGE

    /**
     * How old a kept text must be before the store deletes it once no snapshot and no journal refers to it any
     * more, not negative; one hour by default. It keeps the texts of a write that another store is about to record.
     *
     * @since 1.0.0
     */
    public var grace: Duration = DEFAULT_GRACE

    override val subject: String get() = "history"

    override fun assemble(): HistoryPolicy = HistoryPolicy(
        isEnabled = isEnabled,
        maxEntries = maxEntries,
        maxSize = maxSize,
        maxAge = maxAge,
        grace = grace,
    )
}
