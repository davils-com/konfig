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

package com.davils.konfig.store.internal

import com.davils.kaml.core.Yaml
import com.davils.kaml.core.YamlParseResult
import com.davils.kaml.core.node.YamlEntry
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.core.syntax.YamlSyntaxTree
import com.davils.kaml.core.yaml
import com.davils.kaml.document.patch.JsonPatch
import com.davils.kaml.document.patch.JsonPatchEdit
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kaml.document.pointer.at
import com.davils.konfig.core.ConfigDefinition
import com.davils.kore.core.validation.violation.Severity

private val EMPTY: YamlNode.Mapping = yamlMapping(emptyList())

internal class Sections(private val definition: ConfigDefinition<*>) {
    private val yaml: Yaml = yaml { limits = definition.limits.yaml }

    fun extract(text: String, at: JsonPointer): SectionRead {
        if (at.isRoot) return SectionRead.Found(text)
        val root = rootOf(text)
        val section = root?.at(at)
        val found = section?.let { node -> SectionRead.Found(yaml.emit(node)) }
        return found ?: SectionRead.Missing.takeIf { root != null } ?: SectionRead.Malformed
    }

    fun replace(outer: String?, at: JsonPointer, section: String?): String? {
        val isEmpty = outer == null && section == null
        val isTrivial = at.isRoot || isEmpty
        if (isTrivial) return section
        return replaced(outer, at, section)
    }

    private fun replaced(outer: String?, at: JsonPointer, section: String?): String? {
        val sectionNode = section?.let(::rootOf)
        val tree = outer?.let(::treeOf)
        val isSectionMalformed = section != null && sectionNode == null
        val isOuterMalformed = outer != null && tree == null
        val isMalformed = isSectionMalformed || isOuterMalformed
        if (isMalformed) return outer
        return patched(tree, sectionNode, at)
    }

    private fun patched(source: YamlSyntaxTree?, section: YamlNode?, at: JsonPointer): String {
        val node = source?.let(::rootOf) ?: EMPTY
        val target = section?.let { value -> with(node, at.tokens, value) } ?: without(node, at.tokens)
        val edited = source?.let { tree -> editedOf(tree, node, target) }
        return edited ?: yaml.emit(target)
    }

    private fun editedOf(source: YamlSyntaxTree, node: YamlNode, target: YamlNode): String? {
        val patch = JsonPatch.diff(source = node, target = target, limits = definition.limits.yaml)
        val edit = patch.apply(source) as? JsonPatchEdit.Edited
        return edit?.run { tree.text }
    }

    private fun treeOf(text: String): YamlSyntaxTree? {
        val tree = YamlSyntaxTree.parse(text, yaml)
        val isClean = tree.diagnostics.none { diagnostic -> diagnostic.severity == Severity.Error }
        return tree.takeIf { isClean && rootOf(tree) != null }
    }

    private fun rootOf(text: String): YamlNode? = treeOf(text)?.let(::rootOf)

    private fun rootOf(tree: YamlSyntaxTree): YamlNode? {
        val composed = tree.compose() as? YamlParseResult.Parsed ?: return null
        val documents = composed.stream.documents
        return documents.firstOrNull()?.root ?: EMPTY
    }

    private fun with(node: YamlNode, tokens: List<String>, value: YamlNode): YamlNode {
        val head = tokens.firstOrNull() ?: return value
        val mapping = node as? YamlNode.Mapping ?: EMPTY
        val existing = mapping.entries.firstOrNull { entry -> keyOf(entry) == head }
        val base = existing ?: YamlEntry(key = yamlScalar(head), value = EMPTY)
        val entry = YamlEntry(key = base.key, value = with(base.value, tokens.drop(1), value))
        val entries = mapping.entries.map { candidate -> entry.takeIf { candidate === existing } ?: candidate }
        val added = entries + entry
        return yamlMapping(entries.takeIf { existing != null } ?: added)
    }

    private fun without(node: YamlNode, tokens: List<String>): YamlNode {
        val head = tokens.firstOrNull()
        val mapping = node as? YamlNode.Mapping
        if (head == null || mapping == null) return node
        val rest = tokens.drop(1)
        val entries = mapping.entries.mapNotNull { entry -> entryWithout(entry, head, rest) }
        return yamlMapping(entries)
    }

    private fun entryWithout(entry: YamlEntry, head: String, rest: List<String>): YamlEntry? {
        if (keyOf(entry) != head) return entry
        return YamlEntry(key = entry.key, value = without(entry.value, rest)).takeIf { rest.isNotEmpty() }
    }

    private fun keyOf(entry: YamlEntry): String? = when (val key = entry.key) {
        is YamlNode.Scalar -> key.value
        is YamlNode.Sequence, is YamlNode.Mapping -> null
    }
}
