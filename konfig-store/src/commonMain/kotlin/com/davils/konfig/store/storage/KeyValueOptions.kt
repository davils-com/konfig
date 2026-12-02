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
import com.davils.konfig.store.StoreViolationCodes
import com.davils.konfig.store.internal.KeyCodec
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlin.time.Clock
import kotlin.time.Duration

/**
 * The declaration of a [KeyValueStorageBuilder], validated before the storage is created.
 *
 * @property prefix see [KeyValueStorageBuilder.prefix].
 * @property maxKeys see [KeyValueStorageBuilder.maxKeys].
 * @property maxValueLength see [KeyValueStorageBuilder.maxValueLength].
 * @property grace see [KeyValueStorageBuilder.grace].
 * @property clock see [KeyValueStorageBuilder.clock].
 * @since 1.0.0
 */
public class KeyValueOptions internal constructor(
    public val prefix: String,
    public val maxKeys: Int,
    public val maxValueLength: Int,
    public val grace: Duration,
    public val clock: Clock,
) : Validatable {
    override fun ValidationScope.validate() {
        if (!KeyCodec.isPrefix(prefix)) {
            fail(
                ::prefix,
                "must be 1 to ${KeyCodec.MAX_PREFIX_LENGTH} ASCII letters, digits and '.-_:'",
                StoreViolationCodes.INVALID_SETTING,
            )
        }
        if (maxKeys !in 1..StoreLimits.HARD_KEYS) {
            fail(::maxKeys, "must lie between 1 and ${StoreLimits.HARD_KEYS}", StoreViolationCodes.INVALID_LIMIT)
        }
        if (maxValueLength !in 1..StoreLimits.HARD_VALUE_LENGTH) {
            fail(
                ::maxValueLength,
                "must lie between 1 and ${StoreLimits.HARD_VALUE_LENGTH}",
                StoreViolationCodes.INVALID_LIMIT,
            )
        }
        if (grace.isNegative()) fail(::grace, "must not be negative", StoreViolationCodes.INVALID_SETTING)
    }

    override fun toString(): String =
        "KeyValueOptions(prefix=$prefix, maxKeys=$maxKeys, maxValueLength=$maxValueLength, grace=$grace)"
}
