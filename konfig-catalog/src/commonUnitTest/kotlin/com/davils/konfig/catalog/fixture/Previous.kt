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

package com.davils.konfig.catalog.fixture

import com.davils.kaml.schema.model.JsonSchemaNode
import com.davils.kaml.schema.model.JsonSchemaParsing
import com.davils.konfig.catalog.CatalogPaths
import com.davils.konfig.catalog.CatalogPrevious
import com.davils.konfig.catalog.ExportPlan
import com.davils.konfig.catalog.internal.SchemaNormalization
import com.davils.konfig.catalog.internal.Sha256

internal const val HEADER: String = "format 1\n"

internal fun previousOf(plan: ExportPlan): CatalogPrevious {
    val schemas = plan.export.files.filter { file -> file.path.endsWith(".schema.json") }
    return CatalogPrevious(
        lock = plan.export[CatalogPaths.LOCK],
        schemas = schemas.associate { file -> file.path to file.text },
    )
}

internal fun hashOf(text: String): String = Sha256.hex(text.encodeToByteArray())

internal fun normalizedHashOf(text: String): String {
    val parsed = JsonSchemaNode.parse(text) as? JsonSchemaParsing.Parsed ?: return hashOf(text)
    return SchemaNormalization.hashOf(parsed.schema.toYaml())
}

internal fun lockOf(vararg lines: String): String = lockOfLines(lines.asList())

internal fun lockOfLines(lines: List<String>): String =
    HEADER + lines.joinToString(separator = "") { line -> line + "\n" }
