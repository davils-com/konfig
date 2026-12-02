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

package com.davils.konfig.core.document

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText

/**
 * A text that a configuration text includes with `$include`.
 *
 * ```yaml
 * $include:
 *   - shared.yaml
 *   - path: database.yaml
 *     at: /database
 *     optional: true
 * ```
 *
 * A store resolves [location] within the storage it reads, bounded by the limits of the definition; the core never
 * reads it.
 *
 * @property location the location as written, such as `shared.yaml`.
 * @property isOptional whether a missing text is no failure.
 * @property at where the content of the included text lies in the configuration.
 * @since 1.0.0
 */
public class ConfigInclude internal constructor(
    public val location: String,
    public val isOptional: Boolean,
    public val at: JsonPointer,
) {
    private val facts: List<Any> get() = listOf(location, isOptional, at)

    override fun equals(other: Any?): Boolean = other is ConfigInclude && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String = "ConfigInclude(${SafeText.quoted(location)}, isOptional=$isOptional, at=$at)"
}
