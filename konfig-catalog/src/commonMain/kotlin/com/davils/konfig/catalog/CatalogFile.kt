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

package com.davils.konfig.catalog

/**
 * One file of a [CatalogExport].
 *
 * @property path the path relative to the directory of the catalog, see [CatalogPaths].
 * @property text the content, ending with a line break.
 * @since 1.0.0
 */
public class CatalogFile internal constructor(public val path: String, public val text: String) {
    private val facts: List<String> get() = listOf(path, text)

    override fun equals(other: Any?): Boolean = other is CatalogFile && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    /**
     * Returns the path and the length of the text, never the text.
     *
     * @return the description.
     * @since 1.0.0
     */
    override fun toString(): String = "CatalogFile($path, ${text.length} chars)"
}
