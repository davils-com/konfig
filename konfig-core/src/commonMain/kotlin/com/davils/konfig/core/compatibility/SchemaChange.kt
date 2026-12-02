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

package com.davils.konfig.core.compatibility

import com.davils.kaml.document.pointer.JsonPointer

/**
 * One change between two schemas of a definition.
 *
 * @property pointer the place of the value in a configuration text, with `*` for every item of a list and every
 * value of a map, such as `/routes/` + `*` + `/target`.
 * @property kind what changed.
 * @property keyword the keyword of the schema the change was found at, such as `type`, `required` or `x-konfig-secret`.
 * @since 1.0.0
 */
public class SchemaChange internal constructor(
    public val pointer: JsonPointer,
    public val kind: SchemaChangeKind,
    public val keyword: String,
) {
    private val facts: List<Any> get() = listOf(pointer, kind, keyword)

    override fun equals(other: Any?): Boolean = other is SchemaChange && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String = "SchemaChange('$pointer', $kind, $keyword)"
}
