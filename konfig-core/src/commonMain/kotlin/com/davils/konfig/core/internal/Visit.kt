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

package com.davils.konfig.core.internal

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.isNull
import com.davils.kaml.document.pointer.JsonPointer

internal class Visit(val position: Position, val node: YamlNode) {
    val pointer: JsonPointer get() = position.pointer

    val secret: SecretText?
        get() {
            val scalar = node as? YamlNode.Scalar
            val isText = position.isSecret && !scalar.isNull
            return scalar?.takeIf { isText }?.let { found -> SecretText(pointer, found.value) }
        }
}
