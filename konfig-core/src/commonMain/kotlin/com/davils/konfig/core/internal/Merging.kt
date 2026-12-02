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
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.layer.ConfigLayer
import com.davils.konfig.core.layer.ConfigOrigins
import com.davils.konfig.core.layer.LayerRole
import com.davils.kore.core.failure.contained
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
        val patchLayers = layers.withIndex().filter { (_, layer) -> layer.isPatch }
        patchLayers.sortedBy { (_, layer) -> layer.role == LayerRole.Override }.forEach { (index, layer) ->
            val patched = applied(node, layer)
            if (patched == null) problems += problem(layer.at, ConfigurationViolationCodes.UNREACHABLE, UNREACHABLE)
            if (patched != null) patches += Patch(layer.at, index)
            node = patched ?: node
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
        val below = indexed.filterNot { (_, layer) -> layer.isPatch }
        val ordered = below.sortedBy { (_, layer) -> layer.role != LayerRole.Defaults }
        val named = ordered.map { (index, layer) ->
            YamlLayer(
                index.toString(),
                NodePaths.wrapped(layer.content, layer.at),
            )
        }
        val all = listOf(YamlLayer(DEFAULTS, defaults ?: NodePaths.EMPTY)) + named
        return contained { YamlMerger(definition.mergeOptions, limits).merge(all) }.getOrNull()
    }

    private fun nodeOf(merged: YamlMerged?): YamlNode {
        if (merged == null) return NodePaths.EMPTY
        return merged.node
    }

    private fun applied(node: YamlNode, layer: ConfigLayer): YamlNode? {
        val tokens = layer.at.tokens
        val isReachable = tokens.indices.all { depth ->
            isOpen(NodePaths.valueAt(node, JsonPointer.of(tokens.take(depth))), tokens[depth])
        }
        if (!isReachable) return null
        return NodePaths.with(node, layer.at, layer.content)
    }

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

    private companion object {
        const val TOO_LARGE: String = "The merged configuration exceeds the limits of its definition"

        const val UNREACHABLE: String = "The override does not reach a place of the configuration"
    }
}
