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

package com.davils.konfig.store.internal

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.document.ConfigDocument
import com.davils.konfig.core.layer.ConfigLayer
import com.davils.konfig.core.layer.LayerRole
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.store.ScopeOptions
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceStamp

internal data class LoadedUnit(
    val resource: Resource,
    val scope: ScopeOptions,
    val role: LayerRole,
    val profile: String?,
    val layerAt: JsonPointer,
    val outer: String?,
    val stamp: ResourceStamp,
    val document: ConfigDocument?,
    val content: YamlNode,
    val storedVersion: Int?,
    val isMigrated: Boolean,
    val isNewer: Boolean,
    val isWritable: Boolean,
) {
    val origin: ConfigOrigin.Document get() = originOf(resource, scope, profile)

    val migratedFrom: Int? get() = storedVersion.takeIf { isMigrated }

    private val layerRole: LayerRole get() = LayerRole.Enforced.takeIf { scope.isEnforced } ?: role

    val layer: ConfigLayer
        get() = ConfigLayer(origin = origin, role = layerRole, content = content, at = layerAt, document = document)

    companion object {
        fun originOf(resource: Resource, scope: ScopeOptions, profile: String?): ConfigOrigin.Document {
            val name = resource.name + "#${scope.at.text}".takeUnless { scope.at.isRoot }.orEmpty()
            return ConfigOrigin.Document(name = name, scope = scope.scope, profile = profile)
        }
    }
}
