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

package com.davils.konfig.catalog.internal

import com.davils.konfig.catalog.CatalogEntry
import com.davils.konfig.catalog.CatalogFile
import com.davils.konfig.catalog.CatalogPaths

internal object Rendering {
    private const val MODELINE: String = $$"# yaml-language-server: $schema=./"
    private const val SCHEMA: String = ".schema.json"
    private const val LINE: String = "\n"

    fun rendered(entry: CatalogEntry<*>, application: String): RenderedEntry {
        val id = entry.id
        val version = entry.version
        val schema = entry.schema()
        val schemaText = CanonicalJson.pretty(schema.toYaml())
        val header = DocumentHeader(
            id = id,
            version = version,
            owner = entry.owner ?: application,
            location = entry.location,
        )
        val template = entry.template().text
        val defaults = MODELINE + id + SCHEMA + LINE + lined(template.orEmpty())
        val files = listOf(
            CatalogFile(path = CatalogPaths.defaultsOf(id, version), text = defaults),
            CatalogFile(path = CatalogPaths.schemaOf(id, version), text = schemaText),
            CatalogFile(path = CatalogPaths.documentationOf(id, version), text = Documentation.render(header, schema)),
        )
        return RenderedEntry(
            entry = entry,
            hash = SchemaNormalization.hashOf(schema.toYaml()),
            schema = schema,
            isUnwritable = template == null,
            files = files,
        )
    }

    private fun lined(text: String): String = text.trimEnd() + LINE
}
