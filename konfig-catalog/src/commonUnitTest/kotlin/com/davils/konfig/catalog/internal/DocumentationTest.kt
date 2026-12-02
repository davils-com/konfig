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

import com.davils.kaml.schema.model.JsonSchemaNode
import com.davils.kaml.schema.model.JsonSchemaObject
import com.davils.kaml.schema.model.JsonSchemaParsing
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainInOrder
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf

private val HEADER: DocumentHeader = DocumentHeader(
    id = "shapes",
    version = 3,
    owner = "owner",
    location = "shapes.yaml",
)

private fun schemaOf(text: String): JsonSchemaObject {
    val parsing = JsonSchemaNode.parse(text).shouldBeInstanceOf<JsonSchemaParsing.Parsed>()
    return parsing.schema.shouldBeInstanceOf<JsonSchemaObject>()
}

private const val SHAPES: String = $$"""
{
  "type": "object",
  "required": ["must"],
  "properties": {
    "must": {"type": "string", "deprecated": true, "description": "Needed"},
    "anything": true,
    "never": false,
    "choice": {"oneOf": [{"type": "string"}, {"type": "integer"}]},
    "fixed": {"const": "x"},
    "list": {"type": "array"},
    "map": {"type": "object", "additionalProperties": {"type": "integer"}},
    "plain": {"type": ["object", "null", "boolean", "number"]},
    "free": {},
    "appended": {"type": "array", "x-konfig-merge": "append"},
    "keyed": {"type": "array", "x-konfig-merge": {"by-key": "name"}},
    "odd": {"type": "array", "x-konfig-merge": "other"},
    "flagged": {"type": "string", "x-konfig-secret": true, "x-konfig-requires-restart": true, "default": "hidden"}
  },
  "$defs": {"Other": {"type": "string"}, "Open": true}
}
"""

private const val HEAD: Int = 7

class DocumentationTest : FunSpec({
    context("the documentation") {
        val markdown = Documentation.render(HEADER, schemaOf(SHAPES))

        test("describes every shape of a property") {
            val lines = markdown.lines()
            lines.take(HEAD) shouldContainExactly listOf(
                "# shapes",
                "",
                "- Version: 3",
                "- Owner: owner",
                """- Location: shapes\.yaml""",
                """- Defaults: shapes\.yaml""",
                """- Schema: shapes\.schema\.json""",
            )
            markdown shouldContain """| must | string |  | required\, deprecated | Needed |"""
            markdown shouldContain "| anything | any |  |  |  |"
            markdown shouldContain "| never | nothing |  |  |  |"
            markdown shouldContain "| choice | string or integer |  |  |  |"
            markdown shouldContain """| fixed | constant \"x\" |  |  |  |"""
            markdown shouldContain "| list | array of any |  |  |  |"
            markdown shouldContain "| map | map of integer |  |  |  |"
            markdown shouldContain "| plain | object or null or boolean or number |  |  |  |"
            markdown shouldContain "| free | any |  |  |  |"
            markdown shouldContain "| appended | array of any |  | merges by appending |  |"
            markdown shouldContain "| keyed | array of any |  | merges by key name |  |"
            markdown shouldContain "| odd | array of any |  |  |  |"
            markdown shouldContain """| flagged | string | \*\*\*\* | secret\, restart |  |"""
            markdown shouldNotContain "hidden"
        }

        test("describes a definition without properties by its type") {
            markdown.lines() shouldContainInOrder listOf("## Other", "", "Type: string", "", "## Open", "", "Type: any")
        }

        test("documents the root itself when its reference leads nowhere") {
            val missing = Documentation.render(HEADER, schemaOf($$"""{"$ref": "#/$defs/Missing"}"""))
            missing.lines() shouldContainInOrder listOf("## Properties", "", "Type: Missing")
        }
    }
})
