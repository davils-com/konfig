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

import com.davils.kaml.core.limit.YamlLimits
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.document.patch.JsonPatch
import com.davils.kaml.document.pointer.JsonPointer

internal object Pointers {
    private const val APPEND: String = "-"

    fun changed(old: YamlNode, new: YamlNode, limits: YamlLimits): List<JsonPointer> {
        val operations = JsonPatch.diff(source = old, target = new, limits = limits).operations
        return operations.map { operation -> withoutAppend(operation.path) }.distinct()
    }

    fun collapsed(old: YamlNode, new: YamlNode, limits: YamlLimits): List<JsonPointer> {
        val lifted = changed(old, new, limits).map { pointer -> sequenceAncestorOf(old, new, pointer) ?: pointer }
        val distinct = lifted.distinct()
        return distinct.filterNot { pointer -> distinct.any { other -> other != pointer && pointer.startsWith(other) } }
    }

    private fun withoutAppend(pointer: JsonPointer): JsonPointer {
        val end = pointer.tokens.indexOf(APPEND).takeIf { index -> index >= 0 } ?: return pointer
        return JsonPointer.of(pointer.tokens.take(end))
    }

    private fun sequenceAncestorOf(old: YamlNode, new: YamlNode, pointer: JsonPointer): JsonPointer? {
        val prefixes = (1..pointer.tokens.size).map { size -> JsonPointer.of(pointer.tokens.take(size)) }
        return prefixes.firstOrNull { prefix -> isSequence(old, prefix) || isSequence(new, prefix) }
    }

    private fun isSequence(node: YamlNode, pointer: JsonPointer): Boolean =
        NodePaths.valueAt(node, pointer) is YamlNode.Sequence
}
