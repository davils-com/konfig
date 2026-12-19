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

@file:OptIn(DavilsInternal::class)

package com.davils.konfig.core.layer

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.document.merge.YamlMerged
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.diagnostic.ConfigLocation
import com.davils.konfig.core.internal.NodePaths
import com.davils.konfig.core.internal.Patch
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * The merged layers of a resolution and which layer set which value.
 *
 * [node] is the merged tree as the texts hold it: a secret reference stays a reference and is never replaced by
 * the secret it names, so this tree, unlike the resolved value, is safe to compare against and to write from.
 *
 * @since 1.0.0
 */
public class ConfigOrigins internal constructor(
    layers: List<ConfigLayer>,
    public val node: YamlNode,
    private val merged: YamlMerged?,
    patches: List<Patch>,
    private val below: (Int) -> YamlNode,
) {
    /**
     * The layers as they were handed to the resolution, in that order.
     *
     * @since 1.0.0
     */
    public val layers: List<ConfigLayer> = layers.immutableList()

    private val patches: List<Patch> = patches.immutableList()

    internal val enforced: List<JsonPointer> = this.patches
        .filter { patch -> this.layers[patch.index].role == LayerRole.Enforced }
        .map(Patch::pointer)

    /**
     * Returns the index in [layers] of the layer that set the value at [pointer].
     *
     * @param pointer the place of the value.
     * @return the index, or `null` if no value lies there or the defaults set it.
     * @since 1.0.0
     */
    public fun layerOf(pointer: JsonPointer): Int? {
        if (NodePaths.valueAt(node, pointer) == null) return null
        return nearestLayerOf(pointer)
    }

    /**
     * Returns where the value at [pointer] came from.
     *
     * @param pointer the place of the value.
     * @return the origin, [ConfigOrigin.Default] if no layer set it.
     * @since 1.0.0
     */
    public fun originOf(pointer: JsonPointer): ConfigOrigin {
        val index = layerOf(pointer) ?: return ConfigOrigin.Default
        return layers[index].origin
    }

    /**
     * Returns the place in a text of the value at [pointer], or of its nearest parent that a text holds.
     *
     * @param pointer the place of the value.
     * @return the location, or `null` if no text holds the value.
     * @since 1.0.0
     */
    public fun locationOf(pointer: JsonPointer): ConfigLocation? {
        val index = nearestLayerOf(pointer) ?: return null
        val layer = layers[index]
        return layer.document?.locationOf(NodePaths.relative(pointer = pointer, base = layer.at))
    }

    /**
     * Returns whether a layer of role [LayerRole.Enforced] sets the value at [pointer] or a value that contains it, so
     * that nothing beneath changes it.
     *
     * @param pointer the place of the value.
     * @return `true` if it is enforced; `false` for a mapping of which only some keys are.
     * @since 2.1.0
     */
    public fun isEnforced(pointer: JsonPointer): Boolean = enforced.any { candidate -> pointer.startsWith(candidate) }

    internal fun isEnforcedWithin(pointer: JsonPointer): Boolean =
        isEnforced(pointer) || enforced.any { candidate -> candidate.startsWith(pointer) }

    internal fun beneath(index: Int): YamlNode = below(index)

    private fun nearestLayerOf(pointer: JsonPointer): Int? {
        val patch = patches.lastOrNull { candidate -> pointer.startsWith(candidate.pointer) }
        if (patch != null) return patch.index
        return merged?.originOf(pointer)?.toIntOrNull()
    }

    override fun toString(): String = "ConfigOrigins(layers=${layers.size})"
}
