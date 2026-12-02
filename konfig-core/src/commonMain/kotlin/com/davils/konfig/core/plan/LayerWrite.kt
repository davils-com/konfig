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

import com.davils.kaml.core.node.YamlNode
import com.davils.konfig.core.layer.ConfigLayer

/**
 * The new state of one layer that a [ConfigPlan] writes.
 *
 * @property index the index of the layer in the layers of the resolution.
 * @property layer the layer as it was.
 * @property content the new content of the layer; every secret reference stays a reference.
 * @property text the new text, edited from the text of the layer so that its comments stay.
 * @since 1.0.0
 */
public class LayerWrite internal constructor(
    public val index: Int,
    public val layer: ConfigLayer,
    public val content: YamlNode,
    public val text: String,
) {
    private val facts: List<Any> get() = listOf(index, content, text)

    override fun equals(other: Any?): Boolean = other is LayerWrite && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String = "LayerWrite($index, ${layer.origin})"
}
