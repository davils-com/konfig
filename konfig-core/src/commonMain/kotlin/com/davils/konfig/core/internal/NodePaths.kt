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
import com.davils.kaml.core.node.isNull
import com.davils.kaml.core.node.string
import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.core.node.yamlSequence
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kaml.document.pointer.at

private const val APPEND: String = "-"

private const val ZERO: String = "0"

internal object NodePaths {
    val EMPTY: YamlNode.Mapping = yamlMapping(emptyList())

    fun valueAt(node: YamlNode, pointer: JsonPointer): YamlNode? = node.at(pointer)

    fun with(node: YamlNode?, pointer: JsonPointer, value: YamlNode): YamlNode = with(node, pointer.tokens, value)

    fun without(node: YamlNode, pointer: JsonPointer): YamlNode = without(node, pointer.tokens)

    fun wrapped(content: YamlNode, at: JsonPointer): YamlNode = with(EMPTY, at, content)

    fun renamed(node: YamlNode, pointer: JsonPointer, key: String): YamlNode {
        val parent = JsonPointer.of(pointer.tokens.dropLast(1))
        val mapping = valueAt(node, parent) as? YamlNode.Mapping ?: return node
        val entries = mapping.entries.map { entry ->
            YamlEntry(key = yamlScalar(key), value = entry.value).takeIf { keyOf(entry) == pointer.last } ?: entry
        }
        return with(node, parent, rebuilt(mapping, entries))
    }

    fun isSkeleton(node: YamlNode): Boolean {
        val mapping = node as? YamlNode.Mapping ?: return false
        return mapping.entries.all { entry -> isSkeleton(entry.value) }
    }

    fun keyOf(entry: YamlEntry): String? = when (val key = entry.key) {
        is YamlNode.Scalar -> key.value
        is YamlNode.Sequence, is YamlNode.Mapping -> null
    }

    fun textAt(node: YamlNode, pointer: JsonPointer): String {
        val value = valueAt(node, pointer)
        return value.string().orEmpty()
    }

    fun leavesOf(patch: YamlNode, at: JsonPointer): List<JsonPointer> {
        if (patch !is YamlNode.Mapping) return listOf(at)
        return patch.entries.flatMap { entry -> leavesOf(entry, at) }
    }

    private fun leavesOf(entry: YamlEntry, at: JsonPointer): List<JsonPointer> {
        val key = keyOf(entry)?.takeUnless { entry.value.isNull } ?: return emptyList()
        return leavesOf(entry.value, at.child(key))
    }

    fun valuesOf(node: YamlNode, at: JsonPointer): List<Pair<JsonPointer, YamlNode>> {
        val keyed = entriesOf(node).mapNotNull { entry -> keyOf(entry)?.let { key -> key to entry.value } }
        val isNamed = node is YamlNode.Mapping && keyed.size == node.entries.size
        if (!isNamed) return listOf(at to node)
        return keyed.flatMap { [key, value] -> valuesOf(value, at.child(key)) }
    }

    fun entriesOf(node: YamlNode): List<YamlEntry> = when (node) {
        is YamlNode.Mapping -> node.entries
        is YamlNode.Scalar, is YamlNode.Sequence -> emptyList()
    }

    fun itemsOf(node: YamlNode): List<YamlNode> = when (node) {
        is YamlNode.Sequence -> node.items
        is YamlNode.Scalar, is YamlNode.Mapping -> emptyList()
    }

    fun relative(pointer: JsonPointer, base: JsonPointer): JsonPointer {
        if (!pointer.startsWith(base)) return JsonPointer.ROOT
        return JsonPointer.of(pointer.tokens.drop(base.tokens.size))
    }

    private fun with(node: YamlNode?, tokens: List<String>, value: YamlNode): YamlNode {
        if (tokens.isEmpty()) return value
        val head = tokens.first()
        val rest = tokens.drop(1)
        return when (node) {
            is YamlNode.Sequence -> withItem(sequence = node, token = head, rest = rest, value = value)
            is YamlNode.Mapping -> withEntry(mapping = node, head = head, rest = rest, value = value)
            is YamlNode.Scalar, null -> withEntry(mapping = EMPTY, head = head, rest = rest, value = value)
        }
    }

    private fun withEntry(mapping: YamlNode.Mapping, head: String, rest: List<String>, value: YamlNode): YamlNode {
        val existing = mapping.entries.firstOrNull { entry -> keyOf(entry) == head }
        if (existing == null) {
            val added = YamlEntry(key = yamlScalar(head), value = with(null, rest, value))
            return rebuilt(mapping, mapping.entries.plus(added))
        }
        val entry = YamlEntry(key = existing.key, value = with(existing.value, rest, value))
        return rebuilt(
            mapping,
            mapping.entries.map { candidate -> entry.takeIf { candidate === existing } ?: candidate },
        )
    }

    private fun withItem(sequence: YamlNode.Sequence, token: String, rest: List<String>, value: YamlNode): YamlNode {
        val size = sequence.items.size
        val index = size.takeIf { token == APPEND } ?: indexOf(token)
        check(index != null && index <= size) { "No item of the sequence can be set there" }
        val item = with(sequence.items.getOrNull(index), rest, value)
        val items = buildList {
            addAll(sequence.items.take(index))
            add(item)
            addAll(sequence.items.drop(index + 1))
        }
        return rebuilt(sequence, items)
    }

    private fun without(node: YamlNode, tokens: List<String>): YamlNode {
        if (tokens.isEmpty()) return EMPTY
        return when (node) {
            is YamlNode.Sequence -> withoutItem(node, tokens.first(), tokens.drop(1))
            is YamlNode.Mapping -> withoutEntry(node, tokens.first(), tokens.drop(1))
            is YamlNode.Scalar -> node
        }
    }

    private fun withoutEntry(mapping: YamlNode.Mapping, head: String, rest: List<String>): YamlNode {
        val entries = mapping.entries.mapNotNull { entry ->
            val isTarget = keyOf(entry) == head
            val replaced = YamlEntry(key = entry.key, value = without(entry.value, rest)).takeIf { rest.isNotEmpty() }
            replaced.takeIf { isTarget } ?: entry.takeUnless { isTarget }
        }
        return rebuilt(mapping, entries)
    }

    private fun withoutItem(sequence: YamlNode.Sequence, token: String, rest: List<String>): YamlNode {
        val index = indexOf(token)?.takeIf { found -> found < sequence.items.size } ?: return sequence
        val replacement = listOf(without(sequence.items[index], rest)).filter { rest.isNotEmpty() }
        val items = buildList {
            addAll(sequence.items.take(index))
            addAll(replacement)
            addAll(sequence.items.drop(index + 1))
        }
        return rebuilt(sequence, items)
    }

    fun indexOf(token: String): Int? {
        val isDigits = token.isNotEmpty() && token.all { character -> character in '0'..'9' }
        val isCanonical = isDigits && (token == ZERO || !token.startsWith(ZERO))
        return token.toIntOrNull()?.takeIf { isCanonical }
    }

    fun rebuilt(mapping: YamlNode.Mapping, entries: List<YamlEntry>): YamlNode.Mapping =
        yamlMapping(entries = entries, style = mapping.style, anchor = mapping.anchor, tag = mapping.tag)

    fun rebuilt(sequence: YamlNode.Sequence, items: List<YamlNode>): YamlNode.Sequence =
        yamlSequence(items = items, style = sequence.style, anchor = sequence.anchor, tag = sequence.tag)
}
