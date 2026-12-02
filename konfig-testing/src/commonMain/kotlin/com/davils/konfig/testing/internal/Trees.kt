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

package com.davils.konfig.testing.internal

import com.davils.kaml.core.limit.YamlLimits
import com.davils.kaml.core.node.YamlEntry
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.get
import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.document.patch.JsonPatch
import com.davils.kaml.document.patch.JsonPatchOperation
import com.davils.kaml.document.pointer.JsonPointer

internal object Trees {
    const val PROBE_VALUE: String = "kept by the migration contract"

    fun differenceOf(trees: Pair, limits: YamlLimits): JsonPointer? {
        if (trees.expected == trees.actual) return null
        val patch = JsonPatch.diff(source = trees.expected, target = trees.actual, limits = limits)
        val paths = patch.operations.map(JsonPatchOperation::path)
        return (paths + JsonPointer.ROOT).first()
    }

    fun probed(content: YamlNode, key: String): YamlNode? {
        val mapping = content as? YamlNode.Mapping
        val free = mapping?.takeIf { content[key] == null } ?: return null
        return yamlMapping(free.entries + YamlEntry(key = yamlScalar(key), value = yamlScalar(PROBE_VALUE)))
    }

    fun isProbed(content: YamlNode, key: String): Boolean = content[key] == yamlScalar(PROBE_VALUE)

    data class Pair(val expected: YamlNode, val actual: YamlNode)
}
