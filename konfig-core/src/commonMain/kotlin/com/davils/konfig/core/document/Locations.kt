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

package com.davils.konfig.core.document

import com.davils.kaml.core.syntax.YamlSyntaxTree
import com.davils.kaml.core.syntax.ast.YamlValueSyntax
import com.davils.konfig.core.diagnostic.ConfigLocation
import com.davils.konfig.core.origin.ConfigOrigin

internal object Locations {
    fun of(origin: ConfigOrigin.Document, tree: YamlSyntaxTree, syntax: YamlValueSyntax?): ConfigLocation {
        val found = syntax ?: return at(origin, tree, 0)
        return at(origin, tree, found.node.range.start)
    }

    fun at(origin: ConfigOrigin.Document, tree: YamlSyntaxTree, offset: Int): ConfigLocation {
        val position = tree.lines.positionOf(offset.coerceIn(minimumValue = 0, maximumValue = tree.text.length))
        return ConfigLocation(source = origin.name, line = position.line + 1, column = position.column + 1)
    }
}
