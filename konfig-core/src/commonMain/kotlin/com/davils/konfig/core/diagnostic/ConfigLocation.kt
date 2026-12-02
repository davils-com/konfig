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

package com.davils.konfig.core.diagnostic

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText

/**
 * A place in a configuration text: the name of its source and a line and a column, both counted from 1.
 *
 * @property source the name of the text, such as the name of a file the store read.
 * @property line the line, from 1.
 * @property column the column in UTF-16 code units, from 1.
 * @since 1.0.0
 */
public class ConfigLocation(public val source: String, public val line: Int, public val column: Int) {
    private val facts: List<Any> get() = listOf(source, line, column)

    override fun equals(other: Any?): Boolean = other is ConfigLocation && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String = "${SafeText.text(source)}:$line:$column"
}
