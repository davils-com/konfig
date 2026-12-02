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

import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * The layers read from the environment or from overrides, with what was refused while reading them.
 *
 * @since 1.0.0
 */
public class LayerReading internal constructor(layers: List<ConfigLayer>, diagnostics: List<ConfigDiagnostic>) {
    /**
     * The layers, one per value.
     *
     * @since 1.0.0
     */
    public val layers: List<ConfigLayer> = layers.immutableList()

    /**
     * What was refused, such as variables beyond a limit or variables of colliding properties.
     *
     * @since 1.0.0
     */
    public val diagnostics: List<ConfigDiagnostic> = diagnostics.immutableList()

    override fun toString(): String = "LayerReading(layers=${layers.size}, diagnostics=${diagnostics.size})"
}
