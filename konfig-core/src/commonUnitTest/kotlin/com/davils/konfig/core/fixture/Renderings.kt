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

package com.davils.konfig.core.fixture

import com.davils.kaml.core.node.YamlNode
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.document.ConfigDocument
import com.davils.konfig.core.document.ConfigTemplates
import com.davils.konfig.core.document.ConfigTexts
import com.davils.konfig.core.document.TextRendering
import io.kotest.matchers.types.shouldBeInstanceOf

internal fun <T> templateOf(definition: ConfigDefinition<T>, defaults: T? = null): String {
    val rendering = ConfigTemplates.rendering(definition, defaults)
    return rendering.shouldBeInstanceOf<TextRendering.Rendered>().text
}

internal fun textOf(
    definition: ConfigDefinition<*>,
    document: ConfigDocument?,
    content: YamlNode,
    version: Int = definition.version,
): String {
    val rendering = ConfigTexts.rendering(
        definition = definition,
        document = document,
        content = content,
        version = version,
    )
    return rendering.shouldBeInstanceOf<TextRendering.Rendered>().text
}
