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

package com.davils.konfig.core.restart

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kaml.serialization.YamlDecoding
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.internal.NodePaths
import com.davils.konfig.core.internal.Pointers

/**
 * Holds the values of the properties marked with [RequiresRestart] at the value the program started with, the
 * [boot] value.
 *
 * [hold] gives the value to use for a new resolution: new values everywhere, but the [boot] value below every
 * marked property that changed, listed as pending. The boot value changes only explicitly: a new program starts a
 * new holding with its first value, and [acceptRestart] makes a new value the boot value once the program applied
 * it, such as after restarting a server. A holding is immutable and safe to share.
 *
 * @param T the type of the model.
 * @param definition the configuration.
 * @property boot the value the program started with.
 * @since 1.0.0
 */
public class RestartHolding<T> internal constructor(
    private val definition: ConfigDefinition<T>,
    public val boot: T,
) {
    private val bootNode: YamlNode? by lazy { definition.encodedOrNull(boot) }

    /**
     * Returns the value to use instead of [next].
     *
     * @param next the newly resolved value.
     * @return [next] with the held values and the pending pointers; if the held tree cannot be read as the model,
     * such as after a change of its shape, the [boot] value as a whole, and if a value cannot be written as YAML,
     * the [boot] value with the root pending.
     * @since 1.0.0
     */
    public fun hold(next: T): RestartHold<T> {
        val start = bootNode
        val new = definition.encodedOrNull(next)
        if (start == null || new == null) return RestartHold(boot, listOf(JsonPointer.ROOT))
        return held(start, new, next)
    }

    private fun held(start: YamlNode, new: YamlNode, next: T): RestartHold<T> {
        val changed = Pointers.changed(start, new, definition.limits.yaml)
        val found = changed.mapNotNull { pointer -> restartAt(pointer = pointer, new = new, start = start) }
        val pending = found.distinct()
        if (pending.isEmpty()) return RestartHold(next, pending)
        val held = pending.fold(new) { node, pointer -> restored(node = node, pointer = pointer, start = start) }
        return RestartHold(valueOf(held), pending)
    }

    /**
     * Returns a holding whose boot value is [next], once the program applied it.
     *
     * @param next the value the program applies.
     * @return the new holding; nothing is pending for [next].
     * @since 1.0.0
     */
    public fun acceptRestart(next: T): RestartHolding<T> = RestartHolding(definition, next)

    private fun restartAt(pointer: JsonPointer, new: YamlNode, start: YamlNode): JsonPointer? =
        definition.walk.restartAt(pointer, new) ?: definition.walk.restartAt(pointer, start)

    private fun valueOf(held: YamlNode): T {
        val decoding = definition.revealing.decodeOrFailure(definition.serializer, held)
        val decoded = decoding as? YamlDecoding.Decoded<T> ?: return boot
        return decoded.value
    }

    private fun restored(node: YamlNode, pointer: JsonPointer, start: YamlNode): YamlNode {
        val previous = NodePaths.valueAt(start, pointer) ?: return NodePaths.without(node, pointer)
        return NodePaths.with(node, pointer, previous)
    }

    override fun toString(): String = "RestartHolding(${definition.id})"
}

/**
 * Starts holding the values that need a restart at [boot], the first value of the program.
 *
 * @param T the type of the model.
 * @param boot the value the program started with.
 * @return the holding.
 * @since 1.0.0
 */
public fun <T> ConfigDefinition<T>.restartHolding(boot: T): RestartHolding<T> = RestartHolding(this, boot)
