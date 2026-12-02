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

package com.davils.konfig.core.change

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.origin.ConfigOrigin

/**
 * A value of a configuration that changed. A change names the place of the value, never the value itself, so a
 * change of a secret is safe to publish.
 *
 * @property pointer the place of the value.
 * @property origin where the new value came from.
 * @property cause why it changed.
 * @property isRestartRequired whether the value or one of its parents is marked with
 * [com.davils.konfig.core.restart.RequiresRestart].
 * @since 1.0.0
 */
public class ConfigChange internal constructor(
    public val pointer: JsonPointer,
    public val origin: ConfigOrigin,
    public val cause: ConfigChangeCause,
    public val isRestartRequired: Boolean,
) {
    private val facts: List<Any> get() = listOf(pointer, origin, cause, isRestartRequired)

    override fun equals(other: Any?): Boolean = other is ConfigChange && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String =
        "ConfigChange('$pointer', origin=$origin, cause=$cause, isRestartRequired=$isRestartRequired)"
}
