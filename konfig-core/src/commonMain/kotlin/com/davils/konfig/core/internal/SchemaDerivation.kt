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
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kaml.schema.JsonSchemaReading
import com.davils.kaml.schema.derive.jsonSchemaOf
import com.davils.kaml.schema.jsonSchemaRegistry
import com.davils.kaml.schema.model.JsonSchemaNode
import com.davils.kaml.schema.model.JsonSchemaObject
import com.davils.kaml.schema.model.JsonSchemaParsing
import com.davils.konfig.core.ConfigDefinition

private const val DEFS_PREFIX: String = $$"#/$defs/"

private const val DEFS: String = $$"$defs"

private const val PROPERTIES: String = "properties"

private const val DEFAULT: String = "default"

internal object SchemaDerivation {
    fun <T> derive(definition: ConfigDefinition<T>): DerivedSchema {
        val limits = definition.limits.schema
        val model = modelOf(definition, DerivedDefaults.defaultsOf(definition) ?: NodePaths.EMPTY)
        val reading = jsonSchemaRegistry { this.limits = limits }.read(model) as JsonSchemaReading.Read
        return DerivedSchema(model, reading.schema)
    }

    fun modelOf(definition: ConfigDefinition<*>, defaults: YamlNode): JsonSchemaObject {
        val limits = definition.limits.schema
        val derived = jsonSchemaOf(
            descriptor = definition.serializer.descriptor,
            format = definition.format,
            extension = SchemaKeywords,
            limits = limits,
        )
        val parsed = JsonSchemaNode.of(withDefaults(derived, defaults), limits) as JsonSchemaParsing.Parsed
        return parsed.schema as JsonSchemaObject
    }

    private fun withDefaults(derived: JsonSchemaObject, defaults: YamlNode): YamlNode {
        val root = derived.ref.orEmpty().removePrefix(DEFS_PREFIX)
        return NodePaths.entriesOf(defaults).fold(derived.toYaml()) { node, entry ->
            val pointer = JsonPointer.of(DEFS, root, PROPERTIES, NodePaths.textAt(entry.key, JsonPointer.ROOT), DEFAULT)
            NodePaths.with(node, pointer, entry.value)
        }
    }
}
