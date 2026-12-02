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

import com.davils.kaml.core.node.YamlEntry
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.get
import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.document.patch.JsonPatch
import com.davils.kaml.document.patch.JsonPatchEdit
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.internal.NodePaths
import com.davils.konfig.core.internal.Writing

/**
 * Renders the text of a configuration text after its content changed.
 *
 * The text is edited, not rewritten: the difference between the document and the new content is applied to its
 * syntax tree, so every comment, blank line and style of an unchanged part stays as it was. `$version` is set to
 * the given version and `$include` is kept.
 *
 * @since 1.0.0
 */
public object ConfigTexts {
    private const val DIRECTIVE: String = "%"

    private const val MARKER: String = "---"

    private fun written(
        definition: ConfigDefinition<*>,
        document: ConfigDocument?,
        content: YamlNode,
        version: Int,
    ): String {
        val includes = document?.run { node[ConfigDocuments.INCLUDE_KEY] }
        val target = documentNode(version = version, includes = includes, content = content)
        val base = document?.let { found -> versioned(definition, found, version) }
        val patched = base?.let { found -> patched(definition, found, target) }
        return patched ?: definition.yaml.emit(target)
    }

    /**
     * Returns the text of [document] with [content] and [version], or a new text if there is no document. It never
     * throws: a value that cannot be written as YAML, such as a text with a lone surrogate, or a text beyond the
     * limits of [definition], is reported as [TextRendering.Refused], and nothing should be written.
     *
     * @param definition the configuration.
     * @param document the text as it was read, or `null` for a new one.
     * @param content the new content, without `$version` and `$include`.
     * @param version the version to write; the current one by default.
     * @return the text, or why it was refused.
     * @since 1.0.0
     */
    public fun rendering(
        definition: ConfigDefinition<*>,
        document: ConfigDocument?,
        content: YamlNode,
        version: Int = definition.version,
    ): TextRendering = Writing.rendering {
        written(definition = definition, document = document, content = content, version = version)
    }

    private fun documentNode(version: Int, includes: YamlNode?, content: YamlNode): YamlNode {
        val versionEntry = YamlEntry(key = yamlScalar(ConfigDocuments.VERSION_KEY), value = yamlScalar(version))
        val includeEntry = includes?.let { node ->
            YamlEntry(
                key = yamlScalar(ConfigDocuments.INCLUDE_KEY),
                value = node,
            )
        }
        val entries = NodePaths.entriesOf(content)
        return yamlMapping(listOfNotNull(versionEntry, includeEntry) + entries)
    }

    private fun versioned(definition: ConfigDefinition<*>, document: ConfigDocument, version: Int): ConfigDocument {
        val text = document.text
        val isPrependable = document.version == null && !text.startsWith(DIRECTIVE) && !text.startsWith(MARKER)
        if (!isPrependable) return document
        return prepended(definition, document, "${ConfigDocuments.VERSION_KEY}: $version\n$text")
    }

    private fun prepended(definition: ConfigDefinition<*>, document: ConfigDocument, text: String): ConfigDocument {
        val parsed = ConfigDocuments.parse(definition, document.origin, text) as? DocumentParsing.Parsed
            ?: return document
        return parsed.document
    }

    private fun patched(definition: ConfigDefinition<*>, document: ConfigDocument, target: YamlNode): String? {
        val patch = JsonPatch.diff(source = document.node, target = target, limits = definition.limits.yaml)
        val edit = patch.apply(document.tree) as? JsonPatchEdit.Edited ?: return null
        return edit.tree.text
    }
}
