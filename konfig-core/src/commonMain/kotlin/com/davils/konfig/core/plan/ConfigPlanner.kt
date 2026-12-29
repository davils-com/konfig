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

package com.davils.konfig.core.plan

import com.davils.kaml.core.model.YamlTag
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.core.node.yamlTagged
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.document.ConfigTexts
import com.davils.konfig.core.document.TextRendering
import com.davils.konfig.core.internal.NodePaths
import com.davils.konfig.core.internal.Pointers
import com.davils.konfig.core.internal.Writing
import com.davils.konfig.core.layer.ConfigLayer
import com.davils.konfig.core.layer.ConfigOrigins
import com.davils.konfig.core.layer.LayerRole
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.core.policy.OnPlaintextSecret
import com.davils.konfig.core.resolve.Resolution
import com.davils.konfig.core.secret.SecretReference
import com.davils.kore.core.validation.violation.Severity
import com.davils.kore.core.validation.violation.ViolationCode

/**
 * Plans the minimal writes of a change to the layers of one scope, created by [planner].
 *
 * A planner works on the merged tree as the texts hold it, never on the resolved value: a secret that came from a
 * reference is written back as that reference, in a list or a map as well, so no resolved secret ever reaches a
 * text. A value is written to the layer of the scope that holds it, or else to the deepest layer of the scope that
 * covers its pointer; a value that equals what lies beneath that layer is removed from it instead when
 * [isDefaultElided], and an inherited value that is removed is marked with `!delete`. A planner does no I/O.
 *
 * @param T the type of the model.
 * @param definition the configuration.
 * @property isDefaultElided whether a value that equals what lies beneath is removed instead of written.
 * @since 1.0.0
 */
public class ConfigPlanner<T> internal constructor(
    private val definition: ConfigDefinition<T>,
    public val isDefaultElided: Boolean,
) {
    /**
     * Plans the change of the value of [resolution] to [after] in the layers of [target].
     *
     * @param resolution the current resolution.
     * @param target the scope whose layers take the change.
     * @param after the new value.
     * @return the plan; rejected if no layer of [target] can take a value or a secret would be written in plain
     * text under [OnPlaintextSecret.Refuse], or if a value or a text cannot be written as YAML, with the code
     * [ConfigurationViolationCodes.UNWRITABLE], or if it changes an enforced value, with the code
     * [ConfigurationViolationCodes.ENFORCED].
     * @since 1.0.0
     */
    public fun update(resolution: Resolution.Resolved<T>, target: ConfigScope, after: T): ConfigPlan {
        val old = definition.encodedOrNull(resolution.value)
        val new = definition.encodedOrNull(after)
        if (old == null || new == null) {
            return ConfigPlan(
                writes = emptyList(),
                changed = emptyList(),
                shadowed = emptyList(),
                diagnostics = listOf(Writing.UNWRITABLE),
            )
        }
        return updated(resolution = resolution, target = target, old = old, new = new)
    }

    private fun updated(
        resolution: Resolution.Resolved<T>,
        target: ConfigScope,
        old: YamlNode,
        new: YamlNode,
    ): ConfigPlan {
        val references = referencesOf(old, resolution.node)
        val writes = Pointers.collapsed(old, new, definition.limits.yaml).map { pointer ->
            val found = NodePaths.valueAt(new, pointer)
            val value = found?.let { written ->
                sanitized(
                    value = written,
                    base = pointer,
                    root = new,
                    references = references,
                )
            }
            Write(pointer, value)
        }
        val planning = Planning(resolution.origins, target)
        val enforced = resolution.origins.enforced
        val touched = enforced.filter { pointer ->
            NodePaths.valueAt(old, pointer) != NodePaths.valueAt(new, pointer)
        }
        touched.forEach(planning::refuse)
        writes.forEach { write -> planning.add(write, old, new) }
        return planning.plan(writes.map(Write::pointer))
    }

    /**
     * Plans the removal of the value at [pointer] from every layer of [target], so that what lies beneath applies.
     *
     * @param origins the origins of the current resolution.
     * @param target the scope whose layers lose the value.
     * @param pointer the place of the value.
     * @return the plan; rejected with the code [ConfigurationViolationCodes.ENFORCED] if the value is enforced.
     * @since 1.0.0
     */
    public fun reset(origins: ConfigOrigins, target: ConfigScope, pointer: JsonPointer): ConfigPlan {
        val planning = Planning(origins, target)
        if (origins.isEnforced(pointer)) planning.refuse(pointer)
        planning.writable.filter { index -> holds(origins.layers[index], pointer) }.forEach { index ->
            planning.removeFrom(index, pointer)
        }
        return planning.plan(listOf(pointer).filter { planning.isChanging })
    }

    /**
     * Plans the removal of the values at [pointers] from the texts that set them, whatever their scope, such as the
     * unknown keys under [com.davils.konfig.core.policy.OnUnknown.Drop] or the rejected values under
     * [com.davils.konfig.core.policy.OnInvalid.Repair].
     *
     * @param origins the origins of the current resolution.
     * @param pointers the places of the values.
     * @return the plan.
     * @since 1.0.0
     */
    public fun drop(origins: ConfigOrigins, pointers: List<JsonPointer>): ConfigPlan {
        val planning = Planning(origins, target = null)
        val owners = pointers.mapNotNull { pointer -> ownerOf(origins, pointer) }
        owners.forEach { [index, pointer] -> planning.removeFrom(index, pointer) }
        return planning.plan(owners.map { [_, pointer] -> pointer })
    }

    private fun ownerOf(origins: ConfigOrigins, pointer: JsonPointer): Pair<Int, JsonPointer>? {
        val index = origins.layerOf(pointer) ?: return null
        val layer = origins.layers[index]
        val isOwned = layer.origin is ConfigOrigin.Document && layer.role != LayerRole.Enforced
        return (index to pointer).takeIf { isOwned }
    }

    private fun referencesOf(old: YamlNode, unresolved: YamlNode): Map<String, String> {
        val pairs = definition.walk.walk(old).secrets.map { (pointer, text) ->
            text to NodePaths.textAt(unresolved, pointer)
        }
        return pairs.filter { [_, text] -> SecretReference.parseOrNull(text) != null }.toMap()
    }

    private fun sanitized(
        value: YamlNode,
        base: JsonPointer,
        root: YamlNode,
        references: Map<String, String>,
    ): YamlNode {
        val secrets = definition.walk.secretsAt(pointer = base, root = root, value = value)
        val replaced = secrets.mapNotNull { (pointer, text) ->
            references[text]?.let { found -> pointer to found }
        }
        return replaced.fold(value) { current, [at, reference] ->
            NodePaths.with(current, NodePaths.relative(pointer = at, base = base), yamlScalar(reference))
        }
    }

    private fun holds(layer: ConfigLayer, pointer: JsonPointer): Boolean =
        NodePaths.valueAt(NodePaths.wrapped(layer.content, layer.at), pointer) != null

    override fun toString(): String = "ConfigPlanner(${definition.id}, isDefaultElided=$isDefaultElided)"

    private data class Write(val pointer: JsonPointer, val value: YamlNode?)

    private inner class Planning(private val origins: ConfigOrigins, target: ConfigScope?) {
        val writable: List<Int> = origins.layers.indices.filter { index -> isWritable(origins.layers[index], target) }

        private val contents: MutableMap<Int, YamlNode> = linkedMapOf()

        private val shadowed: MutableList<JsonPointer> = mutableListOf()

        private val diagnostics: MutableList<ConfigDiagnostic> = mutableListOf()

        val isChanging: Boolean get() = changedWrites().isNotEmpty()

        fun add(write: Write, old: YamlNode, new: YamlNode) {
            val index = targetOf(write.pointer)
            if (index == null) {
                diagnostics += problem(
                    pointer = write.pointer,
                    code = ConfigurationViolationCodes.NO_TARGET,
                    severity = Severity.Error,
                    message = NO_TARGET,
                )
                return
            }
            val layer = origins.layers[index]
            val content = contents[index] ?: layer.content
            val relative = NodePaths.relative(pointer = write.pointer, base = layer.at)
            val value = write.value
            val beneath = NodePaths.valueAt(origins.beneath(index), write.pointer)
            val isElided = isDefaultElided && value != null && beneath == value
            contents[index] = withoutHeld(content, relative).takeIf { isElided } ?: replaced(content, relative, value)
            val isShadowed = !isElided && origins.layers.drop(index + 1).any { later -> holds(later, write.pointer) }
            if (isShadowed) shadowed += write.pointer
            if (!isElided && value != null) {
                diagnostics += plaintext(
                    at = write.pointer,
                    value = value,
                    old = old,
                    new = new,
                )
            }
        }

        fun refuse(pointer: JsonPointer) {
            diagnostics += problem(
                pointer = pointer,
                code = ConfigurationViolationCodes.ENFORCED,
                severity = Severity.Error,
                message = ENFORCED,
            )
        }

        fun removeFrom(index: Int, pointer: JsonPointer) {
            val layer = origins.layers[index]
            val content = contents[index] ?: layer.content
            contents[index] = withoutHeld(content, NodePaths.relative(pointer = pointer, base = layer.at))
        }

        fun plan(changed: List<JsonPointer>): ConfigPlan {
            val renderings = changedWrites().map { [index, content] ->
                val layer = origins.layers[index]
                Triple(index, content, ConfigTexts.rendering(definition, layer.document, content))
            }
            val writes = renderings.mapNotNull { [index, content, rendering] ->
                rendering.text?.let { text ->
                    LayerWrite(index = index, layer = origins.layers[index], content = content, text = text)
                }
            }
            val refused = renderings.mapNotNull { [_, _, rendering] ->
                when (rendering) {
                    is TextRendering.Refused -> rendering.diagnostic
                    is TextRendering.Rendered -> null
                }
            }
            val found = diagnostics + refused.distinct()
            return ConfigPlan(writes = writes, changed = changed, shadowed = shadowed, diagnostics = found)
        }

        private fun depthOf(layer: ConfigLayer): Int = layer.at.tokens.size

        private fun changedWrites(): List<Pair<Int, YamlNode>> =
            contents.filter { [index, content] -> content != origins.layers[index].content }.toList()

        private fun targetOf(pointer: JsonPointer): Int? {
            val owner = origins.layerOf(pointer)?.takeIf { index -> index in writable }
            val covering = writable.filter { index ->
                val layer = origins.layers[index]
                layer.role != LayerRole.Profile && pointer.startsWith(layer.at)
            }
            val byDepth = compareBy<Int> { index -> depthOf(origins.layers[index]) }
            val order = byDepth.thenBy { index -> origins.layers[index].role == LayerRole.Root }
            return owner ?: covering.maxWithOrNull(order)
        }

        private fun plaintext(at: JsonPointer, value: YamlNode, old: YamlNode, new: YamlNode): List<ConfigDiagnostic> {
            val severity = SEVERITIES[definition.policies.onPlaintextSecret] ?: return emptyList()
            val secrets = definition.walk.secretsAt(pointer = at, root = new, value = value).filter { (pointer, text) ->
                SecretReference.parseOrNull(text) == null && NodePaths.textAt(old, pointer) != text
            }
            return secrets.map { secret ->
                problem(
                    pointer = secret.pointer,
                    code = ConfigurationViolationCodes.PLAINTEXT_SECRET,
                    severity = severity,
                    message = PLAINTEXT,
                )
            }
        }

        private fun problem(
            pointer: JsonPointer,
            code: ViolationCode,
            severity: Severity,
            message: String,
        ): ConfigDiagnostic = ConfigDiagnostic(
            pointer = pointer,
            code = code,
            severity = severity,
            message = message,
            location = origins.locationOf(pointer),
        )
    }

    private companion object {
        val DELETE: YamlTag = YamlTag("!delete")

        const val NO_TARGET: String = "No writable text of the scope can hold the value"

        const val ENFORCED: String = "The value is enforced and cannot be changed"

        const val PLAINTEXT: String = $$"The secret would be written in plain text; set a reference such as ${env:NAME}"

        val SEVERITIES: Map<OnPlaintextSecret, Severity> = mapOf(
            OnPlaintextSecret.Warn to Severity.Warning,
            OnPlaintextSecret.Refuse to Severity.Error,
        )

        val WRITABLE_ROLES: Set<LayerRole> = setOf(LayerRole.Include, LayerRole.Root, LayerRole.Profile)

        fun isWritable(layer: ConfigLayer, target: ConfigScope?): Boolean {
            val document = layer.origin as? ConfigOrigin.Document ?: return false
            return layer.role in WRITABLE_ROLES && (target == null || document.scope == target)
        }

        fun withoutHeld(content: YamlNode, relative: JsonPointer): YamlNode =
            NodePaths.without(content, relative).takeIf { NodePaths.valueAt(content, relative) != null } ?: content

        fun replaced(content: YamlNode, relative: JsonPointer, value: YamlNode?): YamlNode {
            val isHeld = NodePaths.valueAt(content, relative) != null
            if (value == null && isHeld) return NodePaths.without(content, relative)
            return NodePaths.with(content, relative, value ?: yamlTagged("", DELETE))
        }
    }
}

/**
 * Creates the planner of the writes of this configuration.
 *
 * @param T the type of the model.
 * @param isDefaultElided whether a value that equals what lies beneath is removed instead of written; `true` by
 * default, so that a text holds only what differs from the defaults.
 * @return the planner.
 * @since 1.0.0
 */
public fun <T> ConfigDefinition<T>.planner(isDefaultElided: Boolean = true): ConfigPlanner<T> =
    ConfigPlanner(this, isDefaultElided)
