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

package com.davils.konfig.core.compatibility

import com.davils.kaml.schema.model.JsonSchemaObject
import com.davils.konfig.core.internal.SchemaDiff

/**
 * Compares two schemas of a definition, such as the frozen schema of a released version and
 * [com.davils.konfig.core.ConfigDefinition.schema] of the next one.
 *
 * The comparison works on the typed schema model, follows every `$ref` into `$defs` once per pair of definitions,
 * and is bounded by [com.davils.konfig.core.ConfigurationLimits.MAX_SCHEMA_DEPTH] and
 * [com.davils.konfig.core.ConfigurationLimits.MAX_SCHEMA_CHANGES].
 *
 * @since 1.0.0
 */
public object SchemaCompatibility {
    /**
     * Compares [old] with [new].
     *
     * @param old the schema of the older version.
     * @param new the schema of the newer version.
     * @param hasMigration whether a migration leads from the older version to the newer one, such as
     * `definition.migrations.canReach(from = old, to = new)`.
     * @return the changes and their compatibility.
     * @since 1.0.0
     */
    public fun compare(old: JsonSchemaObject, new: JsonSchemaObject, hasMigration: Boolean = false): SchemaComparison {
        val diff = SchemaDiff(oldRoot = old, newRoot = new)
        diff.run()
        return SchemaComparison(changes = diff.changes, hasMigration = hasMigration, isTruncated = diff.isTruncated)
    }
}
