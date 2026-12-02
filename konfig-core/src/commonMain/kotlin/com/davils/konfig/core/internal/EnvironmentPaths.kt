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

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigurationLimits
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor

internal class EnvironmentPaths(private val root: SerialDescriptor) {
    fun pointerOf(tokens: List<String>): Position? {
        var position: Position? = Position(JsonPointer.ROOT, root, null)
        tokens.forEach { token -> position = position?.let { found -> childOf(found, token) } }
        return position?.takeIf { found -> Shapes.kindOf(found.descriptor) == Shapes.Kind.Leaf }
    }

    private fun childOf(position: Position, token: String): Position? {
        val descriptor = position.descriptor
        return when (Shapes.kindOf(descriptor)) {
            Shapes.Kind.Record -> recordChild(position, Shapes.unwrapped(descriptor), token)
            Shapes.Kind.Items -> itemChild(position, token)
            Shapes.Kind.Entries -> entryChild(position, token)
            Shapes.Kind.Sealed, Shapes.Kind.Leaf, Shapes.Kind.Opaque -> null
        }
    }

    private fun recordChild(position: Position, record: SerialDescriptor, token: String): Position? {
        val matches = (0 until record.elementsCount).filter { index ->
            Words.wordOf(
                record.getElementName(index),
            ) == token
        }
        val index = matches.singleOrNull()?.takeIf { Words.isValidWord(token) } ?: return null
        return Position(position.pointer.child(record.getElementName(index)), record.getElementDescriptor(index), null)
    }

    private fun itemChild(position: Position, token: String): Position? {
        val index = NodePaths.indexOf(token)?.takeIf { found -> found <= ConfigurationLimits.MAX_OVERRIDE_INDEX }
            ?: return null
        return Position(position.pointer.child(index), Shapes.itemOf(position.descriptor), null)
    }

    private fun entryChild(position: Position, token: String): Position? {
        val isTextKey = Shapes.unwrapped(Shapes.keyOf(position.descriptor)).kind == PrimitiveKind.STRING
        val key = token.lowercase().takeIf { isTextKey && token.isNotEmpty() } ?: return null
        return Position(position.pointer.child(key), Shapes.valueOf(position.descriptor), null)
    }
}
