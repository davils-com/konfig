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

package com.davils.konfig.core.plan

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * The writes a [ConfigPlanner] plans for a change, which a store applies only if the plan is not [isRejected].
 *
 * @since 1.0.0
 */
public class ConfigPlan internal constructor(
    writes: List<LayerWrite>,
    changed: List<JsonPointer>,
    shadowed: List<JsonPointer>,
    diagnostics: List<ConfigDiagnostic>,
) {
    /**
     * The layers to write, each once.
     *
     * @since 1.0.0
     */
    public val writes: List<LayerWrite> = writes.immutableList()

    /**
     * The pointers of the values that change.
     *
     * @since 1.0.0
     */
    public val changed: List<JsonPointer> = changed.immutableList()

    /**
     * The pointers of written values that a later layer, such as the environment, still overrides.
     *
     * @since 1.0.0
     */
    public val shadowed: List<JsonPointer> = shadowed.immutableList()

    /**
     * What the planner found, such as a secret that would be written in plain text.
     *
     * @since 1.0.0
     */
    public val diagnostics: List<ConfigDiagnostic> = diagnostics.immutableList()

    /**
     * Whether a diagnostic of severity error forbids the plan.
     *
     * @since 1.0.0
     */
    public val isRejected: Boolean get() = diagnostics.any(ConfigDiagnostic::isError)

    /**
     * Whether no layer changes.
     *
     * @since 1.0.0
     */
    public val isEmpty: Boolean get() = writes.isEmpty()

    override fun toString(): String =
        "ConfigPlan(writes=${writes.size}, changed=${changed.size}, shadowed=${shadowed.size}, " +
            "diagnostics=${diagnostics.size})"
}
