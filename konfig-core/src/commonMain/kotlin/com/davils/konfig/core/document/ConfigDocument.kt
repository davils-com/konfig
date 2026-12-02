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

package com.davils.konfig.core.document

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.syntax.YamlSyntaxTree
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kaml.document.pointer.nearest
import com.davils.konfig.core.diagnostic.ConfigLocation
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * A parsed configuration text, created by [ConfigDocuments.parse].
 *
 * @property origin the text the document was parsed from.
 * @property tree the syntax tree, with every comment and the layout of the text.
 * @property node the whole mapping of the text, with `$version` and `$include`.
 * @property version the `$version` of the text, or `null` if it has none.
 * @property storedVersion the version of the content: [version], or the `unversioned` version of the definition.
 * @property isNewer whether the text was written by a newer version of the definition than the current one.
 * @property content the values of the text, without `$version` and `$include`.
 * @since 1.0.0
 */
public class ConfigDocument internal constructor(
    public val origin: ConfigOrigin.Document,
    public val tree: YamlSyntaxTree,
    public val node: YamlNode,
    public val version: Int?,
    public val storedVersion: Int,
    public val isNewer: Boolean,
    includes: List<ConfigInclude>,
    public val content: YamlNode,
) {
    /**
     * The texts included with `$include`, in their order.
     *
     * @since 1.0.0
     */
    public val includes: List<ConfigInclude> = includes.immutableList()

    /**
     * The text.
     *
     * @since 1.0.0
     */
    public val text: String get() = tree.text

    /**
     * Returns where the value at [pointer], or its nearest parent the text holds, starts in the text.
     *
     * @param pointer the place of the value in the content.
     * @return the location.
     * @since 1.0.0
     */
    public fun locationOf(pointer: JsonPointer): ConfigLocation = Locations.of(origin, tree, tree.nearest(pointer))

    override fun toString(): String = "ConfigDocument($origin, version=${version ?: "none"})"
}
