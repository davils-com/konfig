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

package com.davils.konfig.core.document

import com.davils.kaml.core.emit.YamlCommentsBuilder
import com.davils.kaml.core.emit.yamlComments
import com.davils.kaml.core.node.YamlDocument
import com.davils.kaml.core.node.YamlEntry
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.internal.Comments
import com.davils.konfig.core.internal.DerivedDefaults
import com.davils.konfig.core.internal.NodePaths
import com.davils.konfig.core.internal.Shapes
import com.davils.konfig.core.internal.Writing
import kotlinx.serialization.descriptors.SerialDescriptor

/**
 * Renders a template of a configuration: its defaults as a text with the comments of `@YamlComment`.
 *
 * Every secret shows `SafeText.REDACTED` instead of its value. A property without a default is left out of the
 * template and listed in a comment at its top, never filled with an invented value.
 *
 * @since 1.0.0
 */
public object ConfigTemplates {
    private const val REQUIRED: String = "Required, without a default: "

    /**
     * Renders the template of [definition] and reports, instead of throwing, when its defaults cannot be written as
     * YAML, such as a text with a lone surrogate or a template longer than the longest text of the definition. A
     * comment that YAML cannot carry is left out; a definition with one is refused when it is built.
     *
     * @param T the type of the model.
     * @param definition the configuration.
     * @param defaults the defaults of the application, or `null` for the defaults of the model.
     * @return the text, or why it was refused.
     * @since 1.0.0
     */
    public fun <T> rendering(definition: ConfigDefinition<T>, defaults: T? = null): TextRendering =
        Writing.rendering { written(definition, defaults) }

    private fun <T> written(definition: ConfigDefinition<T>, defaults: T?): String {
        val provided = defaults?.let { value -> definition.format.encodeToNode(definition.serializer, value) }
        val required = definition.required.takeIf { provided == null }.orEmpty()
        val body = provided ?: DerivedDefaults.defaultsOf(definition) ?: NodePaths.EMPTY
        val content = required.fold(body) { node, pointer -> NodePaths.without(node, pointer) }
        val versionKey = yamlScalar(ConfigDocuments.VERSION_KEY)
        val entries = NodePaths.entriesOf(content)
        val root = yamlMapping(listOf(YamlEntry(key = versionKey, value = yamlScalar(definition.version))) + entries)
        val comments = yamlComments {
            if (required.isNotEmpty()) {
                Comments.add(
                    this,
                    versionKey,
                    REQUIRED + required.joinToString { pointer -> pointer.text },
                )
            }
            commented(this, content, definition.serializer.descriptor)
        }
        return definition.yaml.emit(YamlDocument(root), comments)
    }

    private fun commented(builder: YamlCommentsBuilder, node: YamlNode, descriptor: SerialDescriptor) {
        when (Shapes.kindOf(descriptor)) {
            Shapes.Kind.Record -> {
                record(builder, node, Shapes.unwrapped(descriptor))
            }

            Shapes.Kind.Items -> {
                NodePaths.itemsOf(node).forEach { item ->
                    commented(builder, item, Shapes.itemOf(descriptor))
                }
            }

            Shapes.Kind.Entries -> {
                NodePaths.entriesOf(node).forEach { entry ->
                    commented(builder, entry.value, Shapes.valueOf(descriptor))
                }
            }

            Shapes.Kind.Sealed, Shapes.Kind.Leaf, Shapes.Kind.Opaque -> {}
        }
    }

    private fun record(builder: YamlCommentsBuilder, node: YamlNode, record: SerialDescriptor) {
        NodePaths.entriesOf(node).forEach { entry ->
            val index = record.getElementIndex(NodePaths.textAt(entry.key, JsonPointer.ROOT))
            val annotations = record.getElementAnnotations(index)
            Comments.linesOf(annotations).forEach { line -> Comments.add(builder, entry.key, line) }
            commented(builder, entry.value, record.getElementDescriptor(index))
        }
    }
}
