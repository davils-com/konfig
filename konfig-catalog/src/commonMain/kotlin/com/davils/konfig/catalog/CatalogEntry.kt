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

package com.davils.konfig.catalog

import com.davils.kaml.schema.model.JsonSchemaObject
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.document.ConfigTemplates
import com.davils.konfig.core.document.TextRendering
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText

/**
 * One configuration of a [ConfigCatalog], declared with [CatalogBuilder.entry].
 *
 * @param T the type of the model.
 * @property definition the configuration.
 * @property location where the application keeps the configuration, such as `server.yaml` in its configuration
 * directory; shown in the index and the documentation, never resolved.
 * @property owner who owns the configuration, such as a plugin, or `null` for the application.
 * @property defaults the defaults of the application, or `null` for the defaults of the model; they are the defaults
 * of the exported template, schema and documentation, and secrets in them are never exported.
 * @since 1.0.0
 */
public class CatalogEntry<T> internal constructor(
    public val definition: ConfigDefinition<T>,
    public val location: String,
    public val owner: String?,
    public val defaults: T?,
) {
    /**
     * The id of [definition].
     *
     * @since 1.0.0
     */
    public val id: String get() = definition.id

    /**
     * The version of [definition].
     *
     * @since 1.0.0
     */
    public val version: Int get() = definition.version

    internal fun template(): TextRendering = ConfigTemplates.rendering(definition, defaults)

    internal fun schema(): JsonSchemaObject {
        val given = defaults ?: return definition.schema
        return definition.schemaFor(given)
    }

    /**
     * Returns the id, the version, the owner and the location, escaped, never the defaults.
     *
     * @return the description.
     * @since 1.0.0
     */
    override fun toString(): String {
        val shownLocation = SafeText.quoted(location)
        return "CatalogEntry($id, version=$version, owner=${shownOwnerOf(owner)}, location=$shownLocation)"
    }

    private fun shownOwnerOf(name: String?): String {
        if (name == null) return APPLICATION_OWNER
        return SafeText.quoted(name)
    }

    private companion object {
        const val APPLICATION_OWNER: String = "application"
    }
}
