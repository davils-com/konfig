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

package com.davils.konfig.core.layer

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.document.ConfigDocument
import com.davils.konfig.core.origin.ConfigOrigin

/**
 * One source of values of a configuration: the content of a text, an environment variable or an override.
 *
 * @property origin where the values come from.
 * @property role the part the layer plays; see [LayerRole] for the order of a resolution.
 * @property content the values, a mapping for a text, the single value of an override.
 * @property at where the content lies in the configuration, such as `/database` for a text included there.
 * @property document the parsed text the content came from, or `null`; it locates diagnostics and keeps the
 * comments of the text when a planner writes it.
 * @since 1.0.0
 */
public class ConfigLayer(
    public val origin: ConfigOrigin,
    public val role: LayerRole,
    public val content: YamlNode,
    public val at: JsonPointer = JsonPointer.ROOT,
    public val document: ConfigDocument? = null,
) {
    internal val isPatch: Boolean
        get() = when (role) {
            LayerRole.Defaults, LayerRole.Include, LayerRole.Root, LayerRole.Profile -> false
            LayerRole.Remote, LayerRole.Environment, LayerRole.Override, LayerRole.Enforced -> true
        }

    /**
     * Returns this layer with [content] in place of its content.
     *
     * @param content the new content.
     * @return the layer.
     * @since 1.0.0
     */
    public fun withContent(content: YamlNode): ConfigLayer =
        ConfigLayer(origin = origin, role = role, content = content, at = at, document = document)

    override fun toString(): String = "ConfigLayer($origin, $role, at=$at)"
}
