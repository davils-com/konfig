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

import com.davils.kaml.core.node.YamlEntry
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.core.node.yamlSequence
import com.davils.kaml.serialization.YamlDecoding
import com.davils.konfig.core.ConfigDefinition
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind

internal object DerivedDefaults {
    private val SCALARS: Map<SerialKind, YamlNode> = mapOf(
        PrimitiveKind.STRING to yamlScalar(""),
        PrimitiveKind.CHAR to yamlScalar("a"),
        PrimitiveKind.BOOLEAN to yamlScalar(false),
        PrimitiveKind.BYTE to yamlScalar(0),
        PrimitiveKind.SHORT to yamlScalar(0),
        PrimitiveKind.INT to yamlScalar(0),
        PrimitiveKind.LONG to yamlScalar(0),
        PrimitiveKind.FLOAT to yamlScalar(0.0),
        PrimitiveKind.DOUBLE to yamlScalar(0.0),
    )

    fun <T> defaultsOf(definition: ConfigDefinition<T>): YamlNode? {
        val decoding = seedOf(
            definition,
        )?.let { seed -> definition.format.decodeOrFailure(definition.serializer, seed) }
        val decoded = decoding as? YamlDecoding.Decoded<T> ?: return null
        return definition.format.encodeToNode(definition.serializer, decoded.value)
    }

    private fun seedOf(definition: ConfigDefinition<*>): YamlNode? {
        val descriptor = Shapes.unwrapped(definition.serializer.descriptor)
        val entries = definition.required.map { pointer ->
            val name = pointer.tokens.first()
            val placeholder = placeholderOf(descriptor.getElementDescriptor(descriptor.getElementIndex(name)))
            placeholder?.let { value -> YamlEntry(key = yamlScalar(name), value = value) }
        }
        val known = entries.filterNotNull()
        return yamlMapping(known).takeIf { known.size == entries.size }
    }

    private fun placeholderOf(descriptor: SerialDescriptor): YamlNode? {
        val unwrapped = Shapes.unwrapped(descriptor)
        val kind = unwrapped.kind
        val enumFirst = unwrapped.takeIf { kind == SerialKind.ENUM }?.let { found ->
            yamlScalar(
                found.getElementName(0),
            )
        }
        return when (Shapes.kindOf(descriptor)) {
            Shapes.Kind.Leaf -> SCALARS[kind] ?: enumFirst ?: yamlScalar("")
            Shapes.Kind.Items -> yamlSequence(emptyList())
            Shapes.Kind.Entries, Shapes.Kind.Record -> NodePaths.EMPTY
            Shapes.Kind.Sealed, Shapes.Kind.Opaque -> null
        }
    }
}
