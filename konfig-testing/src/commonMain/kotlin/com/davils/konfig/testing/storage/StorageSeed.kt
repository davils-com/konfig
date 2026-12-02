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

package com.davils.konfig.testing.storage

import com.davils.konfig.store.storage.Resource
import com.davils.konfig.testing.TestingLimits
import com.davils.konfig.testing.TestingViolationCodes
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

/**
 * The texts a storage holds at the start of a test, built by [storageSeed] and planted by [seed].
 *
 * Its `toString` shows the number of resources, never a text.
 *
 * @since 1.0.0
 */
public class StorageSeed internal constructor(
    resources: List<Resource>,
    texts: List<String>,
    private val invalid: Int,
    private val isOverflowing: Boolean,
) : Validatable {
    /**
     * The resources, in the order they were declared.
     *
     * @since 1.0.0
     */
    public val resources: List<Resource> = resources.immutableList()

    private val texts: List<String> = texts.immutableList()

    internal val entries: List<Pair<Resource, String>> get() = resources.zip(texts)

    private val facts: List<Any> get() = listOf(resources, texts)

    /**
     * Returns the text of [resource].
     *
     * @param resource the resource.
     * @return the text, or `null` if the seed does not hold [resource].
     * @since 1.0.0
     */
    public fun textOf(resource: Resource): String? = texts.getOrNull(resources.indexOf(resource))

    override fun ValidationScope.validate() {
        if (invalid > 0) fail(::resources, "must name valid resources", TestingViolationCodes.INVALID_SEED)
        if (resources.distinct().size != resources.size) {
            fail(::resources, "must name every resource once", TestingViolationCodes.INVALID_SEED)
        }
        if (isOverflowing) {
            fail(
                ::resources,
                "may hold at most ${TestingLimits.MAX_SEEDED_RESOURCES} resources",
                TestingViolationCodes.TOO_MANY,
            )
        }
    }

    /**
     * Tells whether [other] holds the same texts.
     *
     * @param other the other value.
     * @return `true` if both hold the same resources with the same texts.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is StorageSeed && facts == other.facts

    /**
     * Returns a hash of the seed.
     *
     * @return the hash.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Returns the number of resources, never a text.
     *
     * @return the seed.
     * @since 1.0.0
     */
    override fun toString(): String = "StorageSeed(${resources.size} resources)"
}
