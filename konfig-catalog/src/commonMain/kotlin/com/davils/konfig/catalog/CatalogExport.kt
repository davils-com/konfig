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

package com.davils.konfig.catalog

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * The files of a catalog, rendered without any I/O: for every entry its defaults, schema and documentation, then
 * `index.json` and, last, `versions.lock`.
 *
 * The texts are deterministic: the same catalog and the same previous lock give the same bytes on every target.
 *
 * @since 1.0.0
 */
public class CatalogExport internal constructor(files: List<CatalogFile>) {
    /**
     * The files in the order they are written, `versions.lock` last.
     *
     * @since 1.0.0
     */
    public val files: List<CatalogFile> = files.immutableList()

    /**
     * The paths of [files] in their order.
     *
     * @since 1.0.0
     */
    public val paths: List<String> get() = files.map(CatalogFile::path)

    /**
     * Returns the text of the file at [path].
     *
     * @param path the path relative to the directory of the catalog.
     * @return the text, or `null` if the export has no such file.
     * @since 1.0.0
     */
    public operator fun get(path: String): String? = files.firstOrNull { file -> file.path == path }?.text

    override fun equals(other: Any?): Boolean = other is CatalogExport && files == other.files

    override fun hashCode(): Int = files.hashCode()

    /**
     * Returns the number of files, never their texts.
     *
     * @return the description.
     * @since 1.0.0
     */
    override fun toString(): String = "CatalogExport(files=${files.size})"
}
