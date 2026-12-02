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

package com.davils.konfig.testing.storage

import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.testing.TestingLimits
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Declares the texts of a [StorageSeed].
 *
 * At most [TestingLimits.MAX_SEEDED_RESOURCES] resources are kept; a builder that declares more reports it once.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class StorageSeedBuilder internal constructor() : ValidatingBuilder<StorageSeed>() {
    private val resources: MutableList<Resource> = mutableListOf()
    private val texts: MutableList<String> = mutableListOf()
    private var invalid: Int = 0
    private var isOverflowing: Boolean = false

    override val subject: String get() = "storage seed"

    /**
     * Declares [text] as the text of the configuration resource [name], such as `server.yaml`.
     *
     * @param name the name of the resource in [ResourceArea.Config].
     * @param text its text.
     * @since 1.0.0
     */
    public fun config(name: String, text: String) {
        declare(ResourceArea.Config, name, text)
    }

    /**
     * Declares [text] as the text of the state resource [name], such as `server/journal`.
     *
     * @param name the name of the resource in [ResourceArea.State].
     * @param text its text.
     * @since 1.0.0
     */
    public fun state(name: String, text: String) {
        declare(ResourceArea.State, name, text)
    }

    override fun assemble(): StorageSeed = StorageSeed(
        resources = resources,
        texts = texts,
        invalid = invalid,
        isOverflowing = isOverflowing,
    )

    private fun declare(area: ResourceArea, name: String, text: String) {
        checkOpen()
        val resource = Resource.parseOrNull(area, name)
        if (resource == null) {
            invalid += 1
            return
        }
        if (resources.size >= TestingLimits.MAX_SEEDED_RESOURCES) {
            isOverflowing = true
            return
        }
        resources += resource
        texts += text
    }
}
