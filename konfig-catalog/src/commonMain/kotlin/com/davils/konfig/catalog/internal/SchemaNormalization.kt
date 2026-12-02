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

import com.davils.kaml.core.node.YamlNode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal object SchemaNormalization {
    private val ANNOTATIONS: Set<String> = setOf("description", "title", "examples", $$"$comment", "deprecated")

    private val SCHEMA_MAPS: Set<String> = setOf(
        "properties",
        "patternProperties",
        $$"$defs",
        "definitions",
        "dependentSchemas",
    )

    private val SCHEMA_LISTS: Set<String> = setOf("allOf", "anyOf", "oneOf", "prefixItems")

    private val SCHEMAS: Set<String> = setOf(
        "items",
        "additionalItems",
        "additionalProperties",
        "propertyNames",
        "contains",
        "not",
        "if",
        "then",
        "else",
        "unevaluatedItems",
        "unevaluatedProperties",
        "contentSchema",
    )

    private val IDENTITY: (JsonElement) -> JsonElement = { value -> value }

    private val TRANSFORMS: Map<String, (JsonElement) -> JsonElement> =
        SCHEMA_MAPS.associateWith { ::schemaMapOf } +
            SCHEMA_LISTS.associateWith { ::schemaListOf } +
            SCHEMAS.associateWith { ::normalized }

    fun hashOf(schema: YamlNode): String {
        val text = CanonicalJson.pretty(normalized(CanonicalJson.elementOf(schema)))
        return Sha256.hex(text.encodeToByteArray())
    }

    fun normalized(schema: JsonElement): JsonElement = when (schema) {
        is JsonObject -> schemaOf(schema)
        is JsonArray, is JsonPrimitive -> schema
    }

    private fun schemaOf(schema: JsonObject): JsonObject {
        val kept = schema.filterKeys { keyword -> keyword !in ANNOTATIONS }
        return JsonObject(kept.mapValues { (keyword, value) -> transformOf(keyword)(value) })
    }

    private fun transformOf(keyword: String): (JsonElement) -> JsonElement = TRANSFORMS[keyword] ?: IDENTITY

    private fun schemaMapOf(value: JsonElement): JsonElement = when (value) {
        is JsonObject -> JsonObject(value.mapValues { (_, schema) -> normalized(schema) })
        is JsonArray, is JsonPrimitive -> value
    }

    private fun schemaListOf(value: JsonElement): JsonElement = when (value) {
        is JsonArray -> JsonArray(value.map(::normalized))
        is JsonObject, is JsonPrimitive -> value
    }
}
