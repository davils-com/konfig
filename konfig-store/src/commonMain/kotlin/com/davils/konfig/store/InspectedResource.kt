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

package com.davils.konfig.store

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.layer.LayerRole
import com.davils.konfig.core.origin.ConfigScope

/**
 * One resource of a [ConfigInspection].
 *
 * @property name the name of the resource.
 * @property scope the scope it belongs to.
 * @property profile the profile it belongs to, or `null`.
 * @property role the part it plays: [LayerRole.Root], [LayerRole.Profile] or [LayerRole.Include].
 * @property at where the configuration lies in the resource.
 * @property version the version it was written for, or `null` if it is missing.
 * @property isPresent whether it exists.
 * @property isWritable whether the store may write it.
 * @property isNewer whether a newer version of the definition wrote it.
 * @since 1.0.0
 */
public class InspectedResource internal constructor(
    public val name: String,
    public val scope: ConfigScope,
    public val profile: String?,
    public val role: LayerRole,
    public val at: JsonPointer,
    public val version: Int?,
    public val isPresent: Boolean,
    public val isWritable: Boolean,
    public val isNewer: Boolean,
) {
    private val facts: List<Any?>
        get() = listOf(name, scope, profile, role, at, version, isPresent, isWritable, isNewer)

    override fun equals(other: Any?): Boolean = other is InspectedResource && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String =
        "InspectedResource($name, scope=$scope, role=$role, version=${version ?: "none"}, isPresent=$isPresent, " +
            "isWritable=$isWritable, isNewer=$isNewer)"
}
