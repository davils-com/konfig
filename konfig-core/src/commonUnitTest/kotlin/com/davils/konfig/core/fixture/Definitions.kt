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

import com.davils.knot.environment.Environment
import com.davils.knot.environment.environment
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.configuration
import com.davils.konfig.core.document.ConfigDocument
import com.davils.konfig.core.document.ConfigDocuments
import com.davils.konfig.core.document.DocumentParsing
import com.davils.konfig.core.layer.ConfigLayer
import com.davils.konfig.core.layer.LayerRole
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.origin.ConfigScope
import io.kotest.matchers.types.shouldBeInstanceOf

internal const val SERVER_TEXT: String = "server.yaml"

internal val SERVER: ConfigDefinition<Server> = configuration("server")

internal fun <T> documentOf(
    definition: ConfigDefinition<T>,
    text: String,
    name: String = SERVER_TEXT,
    scope: ConfigScope = ConfigScope.User,
): ConfigDocument {
    val parsing = ConfigDocuments.parse(definition, ConfigOrigin.Document(name, scope), text)
    return parsing.shouldBeInstanceOf<DocumentParsing.Parsed>().document
}

internal fun layerOf(document: ConfigDocument, role: LayerRole = LayerRole.Root): ConfigLayer =
    ConfigLayer(origin = document.origin, role = role, content = document.content, document = document)

internal fun <T> layerOf(
    definition: ConfigDefinition<T>,
    text: String,
    name: String = SERVER_TEXT,
    scope: ConfigScope = ConfigScope.User,
): ConfigLayer = layerOf(documentOf(definition = definition, text = text, name = name, scope = scope))

internal fun environmentOf(variables: Map<String, String>): Environment = environment {
    variables.forEach { (name, value) -> variable(name = name, value = value) }
}
