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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val DEFAULT_DEBOUNCE: Duration = 500.milliseconds
private val DEFAULT_MAX_DELAY: Duration = 5.seconds

/**
 * Declares that the updates of a configuration are written together after a quiet moment instead of one by one.
 *
 * An update then changes [Config.value] at once and is written once no further update came for [debounce], or at
 * the latest [maxDelay] after the first unwritten one; [Config.flush] and [Config.close] write at once. A write that
 * fails discards the unwritten updates, so the value returns to what the storage holds.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class CoalescingBuilder internal constructor() : ValidatingBuilder<Coalescing>() {
    /**
     * How long a quiet moment lasts, positive; 500 milliseconds by default.
     *
     * @since 1.0.0
     */
    public var debounce: Duration = DEFAULT_DEBOUNCE

    /**
     * The longest an update waits, not shorter than [debounce]; 5 seconds by default.
     *
     * @since 1.0.0
     */
    public var maxDelay: Duration = DEFAULT_MAX_DELAY

    override val subject: String get() = "coalescing"

    override fun assemble(): Coalescing = Coalescing(debounce = debounce, maxDelay = maxDelay)
}
