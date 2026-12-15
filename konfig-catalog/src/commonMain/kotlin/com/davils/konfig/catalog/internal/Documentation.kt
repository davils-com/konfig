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

package com.davils.konfig.catalog.internal

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.boolean
import com.davils.kaml.core.node.get
import com.davils.kaml.core.node.string
import com.davils.kaml.schema.model.JsonSchemaBoolean
import com.davils.kaml.schema.model.JsonSchemaNode
import com.davils.kaml.schema.model.JsonSchemaObject
import com.davils.kaml.schema.model.JsonSchemaType
import com.davils.konfig.catalog.CatalogPaths
import com.davils.konfig.core.ConfigSchemaKeywords
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText

internal object Documentation {
    private const val ANY: String = "any"
    private const val NOTHING: String = "nothing"
    private const val OR: String = " or "
    private const val LIST: String = ", "
    private const val SLASH: Char = '/'
    private const val ROW_HEAD: String = "| Property | Type | Default | Flags | Description |"
    private const val ROW_RULE: String = "| --- | --- | --- | --- | --- |"

    fun render(header: DocumentHeader, schema: JsonSchemaObject): String = buildString {
        val root = targetOf(schema)
        val id = header.id
        val version = header.version
        appendLine("# $id")
        appendLine()
        appendLine("- Version: $version")
        appendLine("- Owner: ${Markdown.escaped(header.owner)}")
        appendLine("- Location: ${Markdown.escaped(header.location)}")
        appendLine("- Defaults: ${fileOf(CatalogPaths.defaultsOf(id, version))}")
        appendLine("- Schema: ${fileOf(CatalogPaths.schemaOf(id, version))}")
        appendLine()
        appendLine("## Properties")
        appendLine()
        section(root)
        val others = schema.defs.filterValues { definition -> definition !== root }
        others.forEach { (name, definition) ->
            appendLine()
            appendLine("## ${Markdown.escaped(name)}")
            appendLine()
            section(definition)
        }
    }

    private fun fileOf(path: String): String = Markdown.escaped(path.substringAfterLast(SLASH))

    private fun targetOf(schema: JsonSchemaObject): JsonSchemaNode {
        val name = schema.ref?.substringAfterLast(SLASH)
        return name?.let(schema.defs::get) ?: schema
    }

    private fun StringBuilder.section(node: JsonSchemaNode) {
        val schema = when (node) {
            is JsonSchemaObject -> node
            is JsonSchemaBoolean -> null
        }
        val record = schema?.takeIf { found -> found.properties.isNotEmpty() }
        if (record == null) {
            appendLine("Type: ${Markdown.escaped(typeOf(node))}")
            return
        }
        appendLine(ROW_HEAD)
        appendLine(ROW_RULE)
        val required = record.required
        record.properties.forEach { (name, property) ->
            row(name = name, property = property, isRequired = name in required)
        }
    }

    private fun StringBuilder.row(name: String, property: JsonSchemaNode, isRequired: Boolean) {
        val schema = property as? JsonSchemaObject
        val isSecret = schema.isFlagged(ConfigSchemaKeywords.SECRET)
        val flags = listOfNotNull(
            "required".takeIf { isRequired },
            "secret".takeIf { isSecret },
            "restart".takeIf { schema.isFlagged(ConfigSchemaKeywords.REQUIRES_RESTART) },
            "deprecated".takeIf { schema?.isDeprecated == true },
            mergeOf(schema?.keyword(ConfigSchemaKeywords.MERGE)),
        )
        val default = defaultOf(schema?.default, isSecret)
        val cells = listOf(name, typeOf(property), default, flags.joinToString(LIST), schema?.description.orEmpty())
        val row = cells.joinToString(separator = " | ", prefix = "| ", postfix = " |", transform = Markdown::escaped)
        appendLine(row)
    }

    private fun mergeOf(merge: YamlNode?): String? {
        val key = merge[ConfigSchemaKeywords.MERGE_BY_KEY].string()
        val byKey = key?.let { name -> "merges by key $name" }
        val appended = "merges by appending".takeIf { merge.string() == ConfigSchemaKeywords.MERGE_APPEND }
        return byKey ?: appended
    }

    private fun defaultOf(default: YamlNode?, isSecret: Boolean): String {
        val shown = default?.let(CanonicalJson::compact).orEmpty()
        return SafeText.REDACTED.takeIf { isSecret } ?: shown
    }

    private fun JsonSchemaObject?.isFlagged(keyword: String): Boolean = this?.keyword(keyword).boolean() == true

    private fun typeOf(node: JsonSchemaNode): String = when (node) {
        is JsonSchemaBoolean -> ANY.takeIf { node.isAccepting } ?: NOTHING
        is JsonSchemaObject -> objectTypeOf(node)
    }

    private fun objectTypeOf(schema: JsonSchemaObject): String =
        referenceOf(schema) ?: alternativesOf(schema) ?: valuesOf(schema) ?: typesOf(schema) ?: ANY

    private fun referenceOf(schema: JsonSchemaObject): String? = schema.ref?.substringAfterLast(SLASH)

    private fun alternativesOf(schema: JsonSchemaObject): String? {
        val alternatives = schema.anyOf + schema.oneOf
        return alternatives.takeIf { it.isNotEmpty() }?.joinToString(OR, transform = ::typeOf)
    }

    private fun valuesOf(schema: JsonSchemaObject): String? {
        val constant = schema.const?.let { value -> "constant " + CanonicalJson.compact(value) }
        val values = schema.enum?.joinToString(separator = LIST, prefix = "one of ", transform = CanonicalJson::compact)
        return constant ?: values
    }

    private fun typesOf(schema: JsonSchemaObject): String? {
        val types = schema.types.takeIf { it.isNotEmpty() } ?: return null
        return types.joinToString(OR) { type -> typeNameOf(schema, type) }
    }

    private fun typeNameOf(schema: JsonSchemaObject, type: JsonSchemaType): String = when (type) {
        JsonSchemaType.Array -> "array of " + (schema.items?.let(::typeOf) ?: ANY)

        JsonSchemaType.Object -> objectNameOf(schema)

        JsonSchemaType.Null,
        JsonSchemaType.Boolean,
        JsonSchemaType.Integer,
        JsonSchemaType.Number,
        JsonSchemaType.String,
        -> type.keyword
    }

    private fun objectNameOf(schema: JsonSchemaObject): String {
        val values = schema.additionalProperties as? JsonSchemaObject ?: return JsonSchemaType.Object.keyword
        return "map of " + typeOf(values)
    }
}
