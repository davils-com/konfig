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

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

private fun jsonOf(text: String): JsonElement = Json.parseToJsonElement(text)

private const val ANNOTATED: String = $$"""
{
  "title": "t", "description": "d", "examples": [1], "$comment": "c", "deprecated": true,
  "type": "object",
  "default": {"description": "kept", "title": "kept"},
  "const": {"title": "kept"},
  "enum": [{"description": "kept"}],
  "x-konfig-merge": {"description": "kept"},
  "properties": {"description": {"type": "string", "description": "gone"}, "title": true},
  "patternProperties": {"^a": {"title": "gone"}},
  "$defs": {"Inner": {"description": "gone", "minimum": 1}},
  "dependentSchemas": {"a": {"title": "gone"}},
  "allOf": [{"description": "gone"}, true],
  "items": {"description": "gone", "items": {"title": "gone"}},
  "not": {"$comment": "gone"},
  "anyOf": "not a list",
  "definitions": "not a map"
}
"""

private const val NORMALIZED: String = $$"""
{
  "type": "object",
  "default": {"description": "kept", "title": "kept"},
  "const": {"title": "kept"},
  "enum": [{"description": "kept"}],
  "x-konfig-merge": {"description": "kept"},
  "properties": {"description": {"type": "string"}, "title": true},
  "patternProperties": {"^a": {}},
  "$defs": {"Inner": {"minimum": 1}},
  "dependentSchemas": {"a": {}},
  "allOf": [{}, true],
  "items": {"items": {}},
  "not": {},
  "anyOf": "not a list",
  "definitions": "not a map"
}
"""

class SchemaNormalizationTest : FunSpec({
    context("the normalization") {
        test("leaves out the annotations of every schema and keeps every value and property name") {
            SchemaNormalization.normalized(jsonOf(ANNOTATED)) shouldBe jsonOf(NORMALIZED)
        }

        test("keeps a schema that is no object") {
            SchemaNormalization.normalized(jsonOf("true")) shouldBe jsonOf("true")
            SchemaNormalization.normalized(jsonOf("""{"properties": [], "oneOf": {}}""")) shouldBe
                jsonOf("""{"properties": [], "oneOf": {}}""")
        }
    }
})
