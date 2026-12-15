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
import com.davils.kaml.core.limit.yamlLimits
import com.davils.kaml.core.model.YamlScalarStyle
import com.davils.kaml.core.node.YamlEntry
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.core.yaml
import com.davils.konfig.store.StoreLimits

private const val NODES: Long = 10_000_000L
private const val LINE_BREAK: String = "\n"

internal class TextLeaves(private val valueLength: Int) {
    private val yaml: Yaml = yaml {
        limits = yamlLimits {
            maximumInputLength = StoreLimits.HARD_RESOURCE_SIZE.toInt()
            maximumOutputLength = StoreLimits.HARD_RESOURCE_SIZE.toInt()
            maximumScalarLength = StoreLimits.HARD_RESOURCE_SIZE.toInt()
            maximumNodes = NODES
        }
    }

    fun encoded(text: String, isRaw: Boolean): Encoded {
        val mapping = rootOf(text).takeUnless { isRaw } as? YamlNode.Mapping
        val flat = mapping?.takeIf(::isFlat) ?: return raw(text)
        return Encoded(isRaw = false, leaves = flat.entries.flatMap { entry -> leavesOf(entry, emptyList()) })
    }

    fun canonical(text: String, isRaw: Boolean): Canonical {
        val encoded = encoded(text, isRaw)
        val decoded = encoded.takeUnless(Encoded::isRaw)?.let { found -> decoded(isRaw = false, leaves = found.leaves) }
        return decoded?.let { found -> Canonical(encoded = encoded, text = found) } ?: Canonical(raw(text), text)
    }

    fun decoded(isRaw: Boolean, leaves: List<Leaf>): String? {
        if (isRaw) {
            val chunks = leaves.sortedBy { leaf -> leaf.tokens.firstOrNull()?.toIntOrNull() }
            return chunks.joinToString("") { leaf -> leaf.value }
        }
        val root = Branch()
        val nodes = leaves.map { leaf -> rootOf(leaf.value) }
        val isInserted = leaves.zip(nodes).all { (leaf, node) -> node != null && root.insert(leaf.tokens, node) }
        return yaml.emit(root.node()).takeIf { isInserted }
    }

    private fun raw(text: String): Encoded = Encoded(
        isRaw = true,
        leaves = text.chunked(valueLength).mapIndexed { index, chunk -> Leaf(listOf("$index"), chunk) },
    )

    private fun leavesOf(entry: YamlEntry, tokens: List<String>): List<Leaf> {
        val key = (entry.key as YamlNode.Scalar).value
        val path = tokens + key
        val value = entry.value
        val mapping = when (value) {
            is YamlNode.Mapping -> value
            is YamlNode.Scalar, is YamlNode.Sequence -> null
        }
        val nested = mapping?.takeIf { found -> isFlat(found) && found.entries.isNotEmpty() }
            ?: return listOf(Leaf(path, yaml.emit(value).removeSuffix(LINE_BREAK)))
        return nested.entries.flatMap { child -> leavesOf(child, path) }
    }

    private fun isFlat(mapping: YamlNode.Mapping): Boolean {
        val isPlain = mapping.tag.isCore && mapping.anchor == null
        return isPlain && mapping.entries.all { entry -> isPlainKey(entry.key) }
    }

    private fun isPlainKey(key: YamlNode): Boolean {
        val scalar = key as? YamlNode.Scalar ?: return false
        return scalar.style == YamlScalarStyle.Plain && scalar.tag.isCore && scalar.anchor == null
    }

    private fun rootOf(text: String): YamlNode? {
        val parsed = yaml.parse(text) as? YamlParseResult.Parsed ?: return null
        val documents = parsed.stream.documents
        return documents.firstOrNull()?.root ?: yamlMapping(emptyList())
    }

    private sealed interface Slot {
        fun insert(tokens: List<String>, value: YamlNode): Boolean

        fun node(): YamlNode
    }

    private class Filled(private val value: YamlNode) : Slot {
        override fun insert(tokens: List<String>, value: YamlNode): Boolean = false

        override fun node(): YamlNode = value
    }

    private class Branch : Slot {
        private val children: MutableMap<String, Slot> = linkedMapOf()

        override fun insert(tokens: List<String>, value: YamlNode): Boolean {
            val head = tokens.first()
            val rest = tokens.drop(1)
            if (rest.isEmpty()) return children.put(head, Filled(value)) == null
            val child = children.getOrPut(head) { Branch() }
            return child.insert(rest, value)
        }

        override fun node(): YamlNode = yamlMapping(
            children.map { (key, child) -> YamlEntry(key = yamlScalar(key), value = child.node()) },
        )
    }
}
