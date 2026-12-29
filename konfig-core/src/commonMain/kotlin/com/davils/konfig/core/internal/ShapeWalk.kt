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
import com.davils.kaml.core.node.get
import com.davils.kaml.core.node.string
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigurationLimits
import com.davils.kore.core.text.closeMatches
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.encoding.CompositeDecoder

private const val SUGGESTION_DISTANCE: Int = 2

internal class ShapeWalk(private val root: SerialDescriptor, private val discriminator: String) {
    val start: Position get() = Position(JsonPointer.ROOT, root, null)

    fun walk(node: YamlNode, from: Position = start): Walked {
        val walking = Walking()
        walking.visit(node, from)
        return Walked(walking.visits, walking.unknown)
    }

    fun secretsAt(pointer: JsonPointer, root: YamlNode, value: YamlNode): List<SecretText> {
        val position = navigate(pointer, root) ?: return emptyList()
        return walk(value, position).secrets
    }

    fun restartAt(pointer: JsonPointer, node: YamlNode): JsonPointer? = navigate(pointer, node)?.restartAt

    fun navigate(pointer: JsonPointer, node: YamlNode?): Position? {
        var position: Position? = start
        var current: YamlNode? = node
        pointer.tokens.forEach { token ->
            position = position?.let { found -> childOf(found, token, current) }
            current = current?.let { found -> NodePaths.valueAt(found, JsonPointer.of(token)) }
        }
        return position
    }

    private fun childOf(position: Position, token: String, node: YamlNode?): Position? {
        val descriptor = position.descriptor
        val child = position.pointer.child(token)
        return when (Shapes.kindOf(descriptor)) {
            Shapes.Kind.Record -> {
                recordChild(position, Shapes.unwrapped(descriptor), token)
            }

            Shapes.Kind.Sealed -> {
                sealedChild(position, node, token)
            }

            Shapes.Kind.Items -> {
                NodePaths.indexOf(token)?.let {
                    Position(child, Shapes.itemOf(descriptor), position.restartAt)
                }
            }

            Shapes.Kind.Entries -> {
                Position(child, Shapes.valueOf(descriptor), position.restartAt)
            }

            Shapes.Kind.Leaf, Shapes.Kind.Opaque -> {
                null
            }
        }
    }

    private fun sealedChild(position: Position, node: YamlNode?, token: String): Position? {
        val chosen = subclassOf(position.descriptor, node)
        val candidates = listOfNotNull(chosen).ifEmpty { Shapes.subclassesOf(position.descriptor) }
        val owner = candidates.firstOrNull { candidate -> candidate.getElementIndex(token) >= 0 } ?: return null
        return recordChild(position, owner, token)
    }

    private fun recordChild(position: Position, record: SerialDescriptor, token: String): Position? {
        val index = record.getElementIndex(token).takeIf { found -> found != CompositeDecoder.UNKNOWN_NAME }
            ?: return null
        val child = position.pointer.child(token)
        val restart = position.restartAt ?: child.takeIf { Shapes.isRestartRequired(record, index) }
        return Position(child, record.getElementDescriptor(index), restart)
    }

    private fun subclassOf(descriptor: SerialDescriptor, node: YamlNode?): SerialDescriptor? {
        val type = node[discriminator].string() ?: return null
        return Shapes.subclassesOf(descriptor).firstOrNull { subclass -> subclass.serialName == type }
    }

    private inner class Walking {
        val visits: MutableList<Visit> = mutableListOf()

        val unknown: MutableList<UnknownKey> = mutableListOf()

        fun visit(node: YamlNode, position: Position) {
            visits += Visit(position, node)
            val descriptor = position.descriptor
            when (Shapes.kindOf(descriptor)) {
                Shapes.Kind.Record -> {
                    record(
                        node = node,
                        position = position,
                        record = Shapes.unwrapped(descriptor),
                        reserved = emptySet(),
                    )
                }

                Shapes.Kind.Sealed -> {
                    sealed(node, position)
                }

                Shapes.Kind.Items -> {
                    items(node, position)
                }

                Shapes.Kind.Entries -> {
                    entries(node, position)
                }

                Shapes.Kind.Leaf, Shapes.Kind.Opaque -> {}
            }
        }

        private fun sealed(node: YamlNode, position: Position) {
            val subclass = subclassOf(position.descriptor, node) ?: return
            record(node = node, position = position, record = subclass, reserved = setOf(discriminator))
        }

        private fun record(node: YamlNode, position: Position, record: SerialDescriptor, reserved: Set<String>) {
            val mapping = node as? YamlNode.Mapping ?: return
            val names = record.elementNames.toList()
            mapping.entries.forEach { entry ->
                val key = NodePaths.keyOf(entry)?.takeUnless { found -> found in reserved } ?: return@forEach
                val child = recordChild(position, record, key)
                if (child != null) visit(entry.value, child)
                if (child == null) {
                    unknown += unknownKey(
                        pointer = position.pointer.child(key),
                        key = key,
                        names = names,
                        value = entry.value,
                    )
                }
            }
        }

        private fun unknownKey(pointer: JsonPointer, key: String, names: List<String>, value: YamlNode): UnknownKey {
            val suggestions = closeMatches(
                token = key,
                candidates = names,
                maxCount = ConfigurationLimits.MAX_SUGGESTIONS,
                maxDistance = SUGGESTION_DISTANCE,
                ignoreCase = true,
            )
            return UnknownKey(pointer = pointer, suggestions = suggestions, value = value)
        }

        private fun items(node: YamlNode, position: Position) {
            val sequence = node as? YamlNode.Sequence ?: return
            val item = Shapes.itemOf(position.descriptor)
            sequence.items.forEachIndexed { index, value ->
                visit(value, Position(position.pointer.child(index), item, position.restartAt))
            }
        }

        private fun entries(node: YamlNode, position: Position) {
            val mapping = node as? YamlNode.Mapping ?: return
            val value = Shapes.valueOf(position.descriptor)
            mapping.entries.forEach { entry ->
                val key = NodePaths.keyOf(entry) ?: return@forEach
                visit(entry.value, Position(position.pointer.child(key), value, position.restartAt))
            }
        }
    }
}
