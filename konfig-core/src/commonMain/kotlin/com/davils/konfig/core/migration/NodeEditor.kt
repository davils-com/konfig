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

package com.davils.konfig.core.migration

import com.davils.kaml.core.node.YamlEntry
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kaml.serialization.YamlDecoding
import com.davils.kaml.serialization.YamlFormat
import com.davils.konfig.core.internal.NodePaths
import com.davils.konfig.core.internal.ShapeWalk
import com.davils.konfig.core.internal.UnknownKey
import com.davils.kore.core.annotation.DavilsDsl
import kotlinx.serialization.KSerializer

/**
 * Edits the tree of a configuration text inside a migration, addressed by typed [JsonPointer]s such as
 * `JsonPointer.of("server", "port")` or `"/server/port".toJsonPointer()`.
 *
 * Every operation that finds nothing at its pointer does nothing, so a migration also runs over texts that set only
 * some values. What a migration throws fails it with a diagnostic that names the type of the exception, never its
 * message; the text it ran on stays as it was. An editor is used by one migration at a time.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class NodeEditor internal constructor(root: YamlNode, private val format: YamlFormat) {
    /**
     * The tree as edited so far.
     *
     * @since 1.0.0
     */
    public var node: YamlNode = root
        private set

    /**
     * Returns the value at [pointer], or `null` if there is none.
     *
     * @param pointer the place to read.
     * @return the value, or `null`.
     * @since 1.0.0
     */
    public operator fun get(pointer: JsonPointer): YamlNode? = NodePaths.valueAt(node, pointer)

    /**
     * Returns whether a value lies at [pointer].
     *
     * @param pointer the place to look at.
     * @return `true` if a value lies there.
     * @since 1.0.0
     */
    public fun has(pointer: JsonPointer): Boolean = get(pointer) != null

    /**
     * Puts [value] at [pointer], creating the mappings on the way; the token `-` or the size of a sequence appends
     * to it.
     *
     * @param pointer the place to write.
     * @param value the value.
     * @throws IllegalStateException if the pointer names an item beyond the end of a sequence.
     * @since 1.0.0
     */
    public fun set(pointer: JsonPointer, value: YamlNode) {
        node = NodePaths.with(node, pointer, value)
    }

    /**
     * Puts [value] at [pointer] unless a value lies there already.
     *
     * @param pointer the place to write.
     * @param value the value.
     * @since 1.0.0
     */
    public fun setIfAbsent(pointer: JsonPointer, value: YamlNode) {
        if (!has(pointer)) set(pointer, value)
    }

    /**
     * Removes the value at [pointer].
     *
     * @param pointer the place to clear.
     * @since 1.0.0
     */
    public fun remove(pointer: JsonPointer) {
        node = NodePaths.without(node, pointer)
    }

    /**
     * Moves the value at [from] to [to].
     *
     * @param from the place to take the value from.
     * @param to the place to put it.
     * @since 1.0.0
     */
    public fun move(from: JsonPointer, to: JsonPointer) {
        val value = get(from) ?: return
        remove(from)
        set(to, value)
    }

    /**
     * Renames the key at [pointer] to [key], keeping its value and its place in the mapping.
     *
     * @param pointer the key to rename.
     * @param key the new name.
     * @throws IllegalArgumentException if the mapping already holds [key].
     * @since 1.0.0
     */
    public fun rename(pointer: JsonPointer, key: String) {
        if (has(pointer)) node = NodePaths.renamed(node, pointer, key)
    }

    /**
     * Replaces the value at [pointer] with what [transform] makes of it.
     *
     * @param pointer the place of the value.
     * @param transform the change of the value.
     * @since 1.0.0
     */
    public fun transform(pointer: JsonPointer, transform: (YamlNode) -> YamlNode) {
        val value = get(pointer) ?: return
        set(pointer, transform(value))
    }

    /**
     * Edits every item of the sequence or every value of the mapping at [pointer] with [step], each in an editor
     * of its own whose root is the item.
     *
     * @param pointer the place of the collection.
     * @param step the edit of one item.
     * @since 1.0.0
     */
    public fun each(pointer: JsonPointer, step: NodeEditor.() -> Unit) {
        transform(pointer) { value -> edited(value, step) }
    }

    /**
     * Reads the value at [pointer] as [from], changes it with [transform] and writes the result as [to].
     *
     * @param A the type of the stored value.
     * @param B the type of the new value.
     * @param pointer the place of the value.
     * @param from the serializer of the stored value.
     * @param to the serializer of the new value.
     * @param transform the change.
     * @throws IllegalStateException if the value cannot be read as [from].
     * @since 1.0.0
     */
    public fun <A, B> convert(pointer: JsonPointer, from: KSerializer<A>, to: KSerializer<B>, transform: (A) -> B) {
        transform(pointer) { value -> format.encodeToNode(to, transform(decoded(from, value))) }
    }

    internal fun <A, B> replaceTyped(from: KSerializer<A>, to: KSerializer<B>, transform: (A) -> B) {
        val before = node
        val encoded = format.encodeToNode(to, transform(decoded(from, before)))
        val unknown = ShapeWalk(from.descriptor, format.configuration.classDiscriminator).walk(before).unknown
        node = unknown.fold(encoded) { current, key -> kept(current, key) }
    }

    private fun kept(current: YamlNode, key: UnknownKey): YamlNode {
        val parent = NodePaths.valueAt(current, JsonPointer.of(key.pointer.tokens.dropLast(1)))
        val isFree = NodePaths.valueAt(current, key.pointer) == null && (parent == null || parent is YamlNode.Mapping)
        if (!isFree) return current
        return NodePaths.with(current, key.pointer, key.value)
    }

    private fun <A> decoded(serializer: KSerializer<A>, value: YamlNode): A {
        val decoding = format.decodeOrFailure(serializer, value)
        check(decoding is YamlDecoding.Decoded<A>) { "The value cannot be read as the type the migration expects" }
        return decoding.value
    }

    private fun edited(value: YamlNode, step: NodeEditor.() -> Unit): YamlNode = when (value) {
        is YamlNode.Sequence -> {
            NodePaths.rebuilt(value, value.items.map { item -> editedItem(item, step) })
        }

        is YamlNode.Mapping -> {
            NodePaths.rebuilt(
                value,
                value.entries.map { entry -> YamlEntry(key = entry.key, value = editedItem(entry.value, step)) },
            )
        }

        is YamlNode.Scalar -> {
            value
        }
    }

    private fun editedItem(item: YamlNode, step: NodeEditor.() -> Unit): YamlNode {
        val editor = NodeEditor(item, format)
        editor.step()
        return editor.node
    }

    override fun toString(): String = "NodeEditor(${node.kind})"
}
