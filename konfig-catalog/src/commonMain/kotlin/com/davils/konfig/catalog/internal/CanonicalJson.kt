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

import com.davils.kaml.core.model.YamlTag
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.boolean
import com.davils.kaml.core.node.isNull
import com.davils.kaml.core.node.string
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonUnquotedLiteral

internal object CanonicalJson {
    private const val NULL_KEY: String = "null"
    private const val LINE: String = "\n"
    private const val LINE_BREAK: Char = '\n'
    private const val UNICODE_ESCAPE: String = "\\u"
    private const val HEX_RADIX: Int = 16
    private const val ESCAPE_DIGITS: Int = 4

    private val prettyJson: Json = Json { prettyPrint = true }

    private val NUMERIC: Set<YamlTag> = setOf(YamlTag.INTEGER, YamlTag.FLOAT)

    fun pretty(node: YamlNode): String = pretty(elementOf(node))

    fun pretty(element: JsonElement): String =
        escaped(prettyJson.encodeToString(JsonElement.serializer(), element)) + LINE

    fun compact(node: YamlNode): String = escaped(Json.encodeToString(JsonElement.serializer(), elementOf(node)))

    fun elementOf(node: YamlNode): JsonElement = when (node) {
        is YamlNode.Mapping -> objectOf(node)
        is YamlNode.Sequence -> JsonArray(node.items.map(::elementOf))
        is YamlNode.Scalar -> scalarOf(node)
    }

    private fun objectOf(mapping: YamlNode.Mapping): JsonObject {
        val members = mapping.entries.map { entry -> keyOf(entry.key) to elementOf(entry.value) }
        return JsonObject(members.sortedBy { (key, _) -> key }.toMap())
    }

    private fun keyOf(key: YamlNode): String = key.string() ?: NULL_KEY

    private fun scalarOf(scalar: YamlNode.Scalar): JsonElement =
        nullOf(scalar) ?: truthOf(scalar) ?: numberOf(scalar) ?: JsonPrimitive(scalar.value)

    private fun nullOf(scalar: YamlNode.Scalar): JsonNull? = JsonNull.takeIf { scalar.isNull }

    private fun truthOf(scalar: YamlNode.Scalar): JsonPrimitive? = scalar.boolean()?.let(::JsonPrimitive)

    private fun numberOf(scalar: YamlNode.Scalar): JsonPrimitive? {
        val isNumber = scalar.tag in NUMERIC && JsonNumbers.isNumber(scalar.value)
        return scalar.value.takeIf { isNumber }?.let(::JsonUnquotedLiteral)
    }

    private fun escaped(json: String): String = buildString {
        json.forEach { character ->
            when (character == LINE_BREAK || SafeText.isSafe(character.code)) {
                true -> append(character)
                false -> appendEscape(character)
            }
        }
    }

    private fun StringBuilder.appendEscape(character: Char) {
        val digits = character.code.toString(HEX_RADIX)
        append(UNICODE_ESCAPE).append(digits.padStart(length = ESCAPE_DIGITS, padChar = '0'))
    }
}
