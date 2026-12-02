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

package com.davils.konfig.core.internal

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.yamlNull
import com.davils.kaml.core.node.yamlScalar
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind

internal object Coercion {
    private const val TRUE: String = "true"

    private const val FALSE: String = "false"

    private val TEXTUAL: Set<SerialKind> = setOf(PrimitiveKind.STRING, PrimitiveKind.CHAR, SerialKind.ENUM)

    private val CONVERSIONS: Map<SerialKind, (String) -> YamlNode?> = mapOf(
        PrimitiveKind.BOOLEAN to ::booleanOf,
        PrimitiveKind.BYTE to ::integerOf,
        PrimitiveKind.SHORT to ::integerOf,
        PrimitiveKind.INT to ::integerOf,
        PrimitiveKind.LONG to ::integerOf,
        PrimitiveKind.FLOAT to ::decimalOf,
        PrimitiveKind.DOUBLE to ::decimalOf,
    )

    fun coerced(position: Position?, text: String): YamlNode {
        if (position == null) return yamlScalar(text)
        return coerced(position.descriptor, text)
    }

    private fun coerced(descriptor: SerialDescriptor, text: String): YamlNode {
        val kind = Shapes.unwrapped(descriptor).kind
        val isText = Shapes.isSecret(descriptor) || kind in TEXTUAL
        val isNull = descriptor.isNullable && !isText && text.isEmpty()
        if (isNull) return yamlNull()
        val converted = CONVERSIONS[kind].takeUnless { isText }?.invoke(text)
        return converted ?: yamlScalar(text)
    }

    private fun booleanOf(text: String): YamlNode? {
        val lower = text.lowercase()
        return yamlScalar(lower == TRUE).takeIf { lower == TRUE || lower == FALSE }
    }

    private fun integerOf(text: String): YamlNode? = text.toLongOrNull()?.let(::yamlScalar)

    private fun decimalOf(text: String): YamlNode? {
        val number = text.toDoubleOrNull()?.takeIf(Double::isFinite)
        return number?.let(::yamlScalar)
    }
}
