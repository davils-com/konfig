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

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.schema.derive.JsonSchemaExtension
import com.davils.kaml.schema.derive.JsonSchemaProperty
import com.davils.konfig.core.ConfigSchemaKeywords
import com.davils.konfig.core.annotation.MergeAppend
import com.davils.konfig.core.annotation.MergeByKey
import com.davils.konfig.core.restart.RequiresRestart
import kotlinx.serialization.descriptors.SerialDescriptor

internal object SchemaKeywords : JsonSchemaExtension {
    const val SECRET: String = ConfigSchemaKeywords.SECRET

    const val RESTART: String = ConfigSchemaKeywords.REQUIRES_RESTART

    const val MERGE: String = ConfigSchemaKeywords.MERGE

    private const val APPEND: String = ConfigSchemaKeywords.MERGE_APPEND

    private const val BY_KEY: String = ConfigSchemaKeywords.MERGE_BY_KEY

    override fun propertyKeywords(property: JsonSchemaProperty): Map<String, YamlNode> {
        val annotations = property.annotations
        val keyed = annotations.filterIsInstance<MergeByKey>().map { merge -> yamlMapping { BY_KEY to merge.key } }
        val appended = annotations.filterIsInstance<MergeAppend>().map { yamlScalar(APPEND) }
        val merges = (keyed + appended).take(1).map { merge -> MERGE to merge }
        val secret = listOf(SECRET to yamlScalar(true)).filter { holdsSecret(property.descriptor) }
        val restart = listOf(
            RESTART to yamlScalar(true),
        ).filter { annotations.any { annotation -> annotation is RequiresRestart } }
        return buildMap {
            putAll(secret)
            putAll(restart)
            putAll(merges)
        }
    }

    private fun holdsSecret(descriptor: SerialDescriptor): Boolean = when (Shapes.kindOf(descriptor)) {
        Shapes.Kind.Leaf -> Shapes.isSecret(descriptor)
        Shapes.Kind.Items -> holdsSecret(Shapes.itemOf(descriptor))
        Shapes.Kind.Entries -> holdsSecret(Shapes.valueOf(descriptor))
        Shapes.Kind.Record, Shapes.Kind.Sealed, Shapes.Kind.Opaque -> false
    }
}
