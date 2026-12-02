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

package com.davils.konfig.store.storage

import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.internal.ResourceNames
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText

/**
 * A text of a [ConfigStorage]: a configuration text such as `user/server.yaml`, or a record of the state of the store.
 *
 * A name is 1 to [StoreLimits.MAX_RESOURCE_NAME_LENGTH] characters of segments joined by `/`; a segment starts with
 * an ASCII letter or digit and holds ASCII letters, digits, `.`, `_` and `-`, so a name never climbs out of its
 * area. A name in [ResourceArea.Config] may start with a scheme and `://`, such as `system://shared/base.yaml`, which
 * names a place outside the root of the storage that only an include of an allowed scheme reaches.
 *
 * @property area the area the resource lies in.
 * @property name the name.
 * @throws IllegalArgumentException if [name] breaks the grammar; the message shows it escaped.
 * @since 1.0.0
 */
public class Resource(public val area: ResourceArea, public val name: String) : Comparable<Resource> {
    init {
        require(ResourceNames.isValid(area, name)) { "${SafeText.quoted(name)} is no name of a resource" }
    }

    /**
     * The scheme of the name, or `null` for a name below the root of the storage.
     *
     * @since 1.0.0
     */
    public val scheme: String? get() = ResourceNames.schemeOf(name)

    /**
     * The path of the name without its scheme, such as `user/server.yaml`.
     *
     * @since 1.0.0
     */
    public val path: String get() = ResourceNames.pathOf(name)

    /**
     * The directory of the path, such as `user`, or the empty text for a resource at the root.
     *
     * @since 1.0.0
     */
    public val directory: String get() = path.substringBeforeLast(delimiter = '/', missingDelimiterValue = "")

    /**
     * The last segment of the path, such as `server.yaml`.
     *
     * @since 1.0.0
     */
    public val fileName: String get() = path.substringAfterLast('/')

    private val facts: List<Any> get() = listOf(area, name)

    override fun compareTo(other: Resource): Int = compareValuesBy(a = this, b = other, Resource::area, Resource::name)

    override fun equals(other: Any?): Boolean = other is Resource && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String = "$area:$name"

    /**
     * Checks names of resources.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * Returns whether [name] is a valid name of a resource in [area].
         *
         * @param area the area.
         * @param name the name.
         * @return `true` if it is.
         * @since 1.0.0
         */
        public fun isValid(area: ResourceArea, name: String): Boolean = ResourceNames.isValid(area, name)

        /**
         * Returns the resource [name] in [area], or `null` if the name is not valid there.
         *
         * @param area the area.
         * @param name the name.
         * @return the resource, or `null`.
         * @since 1.0.0
         */
        public fun parseOrNull(area: ResourceArea, name: String): Resource? =
            name.takeIf { candidate -> isValid(area, candidate) }?.let { valid -> Resource(area, valid) }
    }
}
