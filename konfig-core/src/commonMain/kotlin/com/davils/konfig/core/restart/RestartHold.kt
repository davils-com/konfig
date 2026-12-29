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

package com.davils.konfig.core.restart

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * The value a program uses while values that need a restart are held, created by [RestartHolding.hold].
 *
 * @param T the type of the model.
 * @property value the new value, except below every pending pointer, where it keeps the value of the start.
 * @param pending the properties whose new value waits for a restart.
 * @since 1.0.0
 */
public class RestartHold<out T> internal constructor(public val value: T, pending: List<JsonPointer>) {
    /**
     * The properties marked with [RequiresRestart] whose new value waits for a restart.
     *
     * @since 1.0.0
     */
    public val pending: List<JsonPointer> = pending.immutableList()

    /**
     * Whether a value waits for a restart.
     *
     * @since 1.0.0
     */
    public val isPending: Boolean get() = pending.isNotEmpty()

    override fun toString(): String = "RestartHold(pending=$pending)"
}
