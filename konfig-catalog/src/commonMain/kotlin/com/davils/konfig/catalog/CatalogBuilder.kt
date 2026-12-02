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

package com.davils.konfig.catalog

import com.davils.konfig.core.ConfigDefinition
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Declares the entries of a [ConfigCatalog] and the ids it retired.
 *
 * A builder is used once, inside [catalog], and is not safe to share between threads. Entries and retired ids
 * beyond [CatalogLimits.MAX_ENTRIES] and [CatalogLimits.MAX_RETIRED] are not kept but reported once.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class CatalogBuilder internal constructor(private val application: String) :
    ValidatingBuilder<ConfigCatalog>() {
    private val entries: MutableList<CatalogEntry<*>> = mutableListOf()
    private val retired: MutableList<String> = mutableListOf()
    private var isEntryOverflow: Boolean = false
    private var isRetiredOverflow: Boolean = false

    /**
     * Adds the configuration [definition].
     *
     * @param T the type of the model.
     * @param definition the configuration; its id must be unique in the catalog.
     * @param location where the application keeps the configuration, of at most
     * [CatalogLimits.MAX_LOCATION_LENGTH] characters that can be shown as they are; `<id>.yaml` by default.
     * @param owner who owns the configuration, a lower-case name such as `com.example.plugin` of at most
     * [CatalogLimits.MAX_OWNER_LENGTH] characters, or `null` for the application; `null` by default.
     * @param defaults the defaults of the application, or `null` for the defaults of the model; `null` by default.
     * @since 1.0.0
     */
    public fun <T> entry(
        definition: ConfigDefinition<T>,
        location: String = "${definition.id}.yaml",
        owner: String? = null,
        defaults: T? = null,
    ) {
        checkOpen()
        if (entries.size >= CatalogLimits.MAX_ENTRIES) {
            isEntryOverflow = true
            return
        }
        entries += CatalogEntry(definition = definition, location = location, owner = owner, defaults = defaults)
    }

    /**
     * Retires the configuration [id]: its frozen versions stay in `versions.lock`, but it is no longer exported and
     * its removal is not refused. Retiring an id twice is the same as once.
     *
     * @param id the id of a configuration that has no entry any more.
     * @since 1.0.0
     */
    public fun retire(id: String) {
        checkOpen()
        val isKnown = id in retired
        val isFull = !isKnown && retired.size >= CatalogLimits.MAX_RETIRED
        if (isFull) isRetiredOverflow = true
        if (!isKnown && !isFull) retired += id
    }

    override fun assemble(): ConfigCatalog = ConfigCatalog(
        application = application,
        entries = entries,
        retired = retired,
        isEntryOverflow = isEntryOverflow,
        isRetiredOverflow = isRetiredOverflow,
    )
}
