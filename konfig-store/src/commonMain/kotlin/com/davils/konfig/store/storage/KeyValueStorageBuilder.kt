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

package com.davils.konfig.store.storage

import com.davils.konfig.store.StoreLimits
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

private const val DEFAULT_PREFIX: String = "config:"
private val DEFAULT_GRACE: Duration = 1.hours

/**
 * Declares how [keyValueStorage] lays configurations out in a [KeyValueStore].
 *
 * A builder is used once and is not safe to share between threads.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class KeyValueStorageBuilder internal constructor() : ValidatingBuilder<KeyValueOptions>() {
    /**
     * The prefix of every key the storage writes, 1 to 64 ASCII letters, digits and `.`, `-`, `_` and `:`;
     * `config:` by default. Two storages on one store stay apart by their prefixes.
     *
     * @since 1.0.0
     */
    public var prefix: String = DEFAULT_PREFIX

    /**
     * The most keys one resource takes, from 1 to [StoreLimits.HARD_KEYS]; [StoreLimits.MAX_KEYS] by default. A
     * write of a resource that needs more is refused with [StorageFailure.TooMany] before anything is written.
     *
     * @since 1.0.0
     */
    public var maxKeys: Int = StoreLimits.MAX_KEYS

    /**
     * The longest value of one key, from 1 to [StoreLimits.HARD_VALUE_LENGTH] and never more than the store takes;
     * [StoreLimits.MAX_VALUE_LENGTH] by default. A longer value is refused with [StorageFailure.TooLarge] before
     * anything is written.
     *
     * @since 1.0.0
     */
    public var maxValueLength: Int = StoreLimits.MAX_VALUE_LENGTH

    /**
     * How old the keys of an unfinished write, which a crash or a closed tab left behind, must be before a later
     * write removes them, not negative; one hour by default.
     *
     * @since 1.0.0
     */
    public var grace: Duration = DEFAULT_GRACE

    /**
     * The clock that dates the generations of the keys; [Clock.System] by default.
     *
     * @since 1.0.0
     */
    public var clock: Clock = Clock.System

    override val subject: String get() = "key-value storage"

    override fun assemble(): KeyValueOptions = KeyValueOptions(
        prefix = prefix,
        maxKeys = maxKeys,
        maxValueLength = maxValueLength,
        grace = grace,
        clock = clock,
    )
}
