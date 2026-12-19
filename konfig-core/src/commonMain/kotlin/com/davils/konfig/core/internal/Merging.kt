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
import com.davils.kaml.core.limit.yamlLimits
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.isNull
import com.davils.kaml.document.merge.YamlLayer
import com.davils.kaml.document.merge.YamlMerged
import com.davils.kaml.document.merge.YamlMerger
import com.davils.kaml.document.patch.JsonMergePatch
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.layer.ConfigLayer
import com.davils.konfig.core.layer.ConfigOrigins
import com.davils.konfig.core.layer.LayerRole
import com.davils.kore.core.failure.isolated
import com.davils.kore.core.validation.violation.Severity
import com.davils.kore.core.validation.violation.ViolationCode

private const val DEFAULTS: String = "defaults"

internal class Merging(private val definition: ConfigDefinition<*>, private val defaults: YamlNode?) {
    private val limits: YamlLimits = yamlLimits(definition.limits.yaml) {
        maximumNodes = ConfigurationLimits.HARD_NODES
    }

    fun merged(layers: List<ConfigLayer>): Merge {
        val problems = mutableListOf<ConfigDiagnostic>()
        val base = mergedOf(layers, layers.size)
        if (base == null) problems += problem(JsonPointer.ROOT, ConfigurationViolationCodes.TOO_LARGE, TOO_LARGE)
        var node: YamlNode = nodeOf(base)
        val patches = mutableListOf<Patch>()
        val patchLayers = layers.withIndex().filter { [_, layer] -> layer.isPatch }
        patchLayers.sortedBy { [_, layer] -> rankOf(layer.role) }.forEach { [index, layer] ->
            val patched = patchedOf(node, layer)
            if (patched == null) problems += refusalOf(layer)
            patched?.let { found ->
                patches += found.pointers.map { pointer -> Patch(pointer, index) }
                node = found.node
            }
        }
        val origins = ConfigOrigins(
            layers = layers,
            node = node,
            merged = base,
            patches = patches,
            below = { index -> nodeOf(mergedOf(layers, index)) },
        )
        return Merge(origins, problems)
    }

    private fun mergedOf(layers: List<ConfigLayer>, count: Int): YamlMerged? {
        val indexed = layers.take(count).withIndex()
        val below = indexed.filterNot { [_, layer] -> layer.isPatch }
        val ordered = below.sortedBy { [_, layer] -> layer.role != LayerRole.Defaults }
        val named = ordered.map { [index, layer] ->
            YamlLayer(
                index.toString(),
                NodePaths.wrapped(layer.content, layer.at),
            )
        }
        val all = listOf(YamlLayer(DEFAULTS, defaults ?: NodePaths.EMPTY)) + named
        return isolated { YamlMerger(definition.mergeOptions, limits).merge(all) }.getOrNull()
    }

    private fun nodeOf(merged: YamlMerged?): YamlNode {
        if (merged == null) return NodePaths.EMPTY
        return merged.node
    }

    private fun patchedOf(node: YamlNode, layer: ConfigLayer): Patched? {
        if (layer.role == LayerRole.Enforced) return enforced(node, layer)
        return overridden(node, layer)
    }

    private fun enforced(node: YamlNode, layer: ConfigLayer): Patched {
        val values = NodePaths.valuesOf(layer.content, layer.at)
        val set = values.fold(node) { current, [pointer, value] -> NodePaths.with(current, pointer, value) }
        return Patched(set, values.map { [pointer, _] -> pointer })
    }

    private fun overridden(node: YamlNode, layer: ConfigLayer): Patched? {
        val tokens = layer.at.tokens
        val isReachable = tokens.indices.all { depth ->
            isOpen(NodePaths.valueAt(node, JsonPointer.of(tokens.take(depth))), tokens[depth])
        }
        if (!isReachable) return null
        return applied(node, layer)
    }

    private fun applied(node: YamlNode, layer: ConfigLayer): Patched? {
        if (layer.role == LayerRole.Remote) return mergedPatch(node, layer)
        return Patched(NodePaths.with(node, layer.at, layer.content), listOf(layer.at))
    }

    private fun mergedPatch(node: YamlNode, layer: ConfigLayer): Patched? {
        val target = NodePaths.valueAt(node, layer.at) ?: NodePaths.EMPTY
        val merged = isolated { JsonMergePatch(layer.content, limits).apply(target) }.getOrNull() ?: return null
        val pointers = NodePaths.leavesOf(layer.content, layer.at)
        return Patched(NodePaths.with(node, layer.at, merged), pointers)
    }

    private fun refusalOf(layer: ConfigLayer): ConfigDiagnostic {
        if (layer.role == LayerRole.Remote) {
            return problem(layer.at, ConfigurationViolationCodes.TOO_LARGE, REMOTE_TOO_LARGE)
        }
        return problem(layer.at, ConfigurationViolationCodes.UNREACHABLE, UNREACHABLE)
    }

    private fun rankOf(role: LayerRole): Int = RANKS[role] ?: 0

    private fun isOpen(parent: YamlNode?, token: String): Boolean = when (parent) {
        null, is YamlNode.Mapping -> true
        is YamlNode.Sequence -> isWithin(NodePaths.indexOf(token), parent)
        is YamlNode.Scalar -> parent.isNull
    }

    private fun isWithin(index: Int?, sequence: YamlNode.Sequence): Boolean =
        index != null && index <= sequence.items.size

    private fun problem(pointer: JsonPointer, code: ViolationCode, message: String): ConfigDiagnostic =
        ConfigDiagnostic(pointer = pointer, code = code, severity = Severity.Error, message = message)

    data class Merge(val origins: ConfigOrigins, val diagnostics: List<ConfigDiagnostic>)

    private class Patched(val node: YamlNode, val pointers: List<JsonPointer>)

    private companion object {
        val RANKS: Map<LayerRole, Int> = mapOf(
            LayerRole.Environment to 1,
            LayerRole.Override to 2,
            LayerRole.Enforced to 3,
        )

        const val TOO_LARGE: String = "The merged configuration exceeds the limits of its definition"

        const val UNREACHABLE: String = "The override does not reach a place of the configuration"

        const val REMOTE_TOO_LARGE: String =
            "The merge patch does not reach a place of the configuration or exceeds the limits of its definition"
    }
}
