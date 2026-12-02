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

package com.davils.konfig.store

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * What a configuration is made of, for a diagnosis: its resources, its warnings and its value with every secret
 * masked, created by [Config.inspect].
 *
 * @property id the id of the definition.
 * @property version the version of the definition.
 * @property isWritable whether the configuration can be written.
 * @property isDegraded whether the last reload failed, so that the value is the last good one.
 * @property text the value as YAML, every [com.davils.konfig.core.secret.Secret] shown as `****`.
 * @since 1.0.0
 */
public class ConfigInspection internal constructor(
    public val id: String,
    public val version: Int,
    resources: List<InspectedResource>,
    warnings: List<ConfigDiagnostic>,
    pendingRestart: List<JsonPointer>,
    public val isWritable: Boolean,
    public val isDegraded: Boolean,
    public val text: String,
) {
    /**
     * The resources in the order they are merged.
     *
     * @since 1.0.0
     */
    public val resources: List<InspectedResource> = resources.immutableList()

    /**
     * The warnings of the last resolution.
     *
     * @since 1.0.0
     */
    public val warnings: List<ConfigDiagnostic> = warnings.immutableList()

    /**
     * The values that wait for a restart.
     *
     * @since 1.0.0
     */
    public val pendingRestart: List<JsonPointer> = pendingRestart.immutableList()

    override fun toString(): String =
        "ConfigInspection($id, version=$version, resources=${resources.size}, warnings=${warnings.size}, " +
            "isWritable=$isWritable, isDegraded=$isDegraded)"
}
