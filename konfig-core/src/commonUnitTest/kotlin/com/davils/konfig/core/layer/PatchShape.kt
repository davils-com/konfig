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

package com.davils.konfig.core.layer

import com.davils.konfig.core.ConfigurationLimits
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val KEY: String = "k"

internal fun objectOf(vararg members: Pair<String, JsonElement>): JsonObject = JsonObject(mapOf(*members))

internal fun nested(levels: Int): JsonElement =
    (1..levels).fold<Int, JsonElement>(JsonPrimitive(1)) { inner, level -> wrapped(inner, levels - level) }

private fun wrapped(inner: JsonElement, outside: Int): JsonElement {
    if (outside % 2 == 1) return JsonArray(listOf(inner))
    return objectOf(KEY to inner)
}

internal fun membersOf(count: Int): JsonObject {
    val members = (0 until count).associate { index -> "m$index" to JsonNull }
    return JsonObject(members)
}

internal fun bytesOf(text: String): Int = text.encodeToByteArray().size

internal class PatchShape(val depth: Int, val width: Int, val unit: String, val repeats: Int) {
    private val deepKeys: Int = (depth - 1).coerceAtLeast(0)

    val element: JsonElement = objectOf(
        "deep" to nested(deepKeys),
        "wide" to membersOf(width),
        "text" to JsonPrimitive(unit.repeat(repeats)),
    )

    val isWithin: Boolean
        get() {
            val levels = maxOf(a = depth, b = 2)
            val keys = ROOT_MEMBERS + deepKeys + width
            val objectLevels = (deepKeys + 1) / 2
            val wideBytes = (0 until width).sumOf { index -> bytesOf("m$index") + bytesOf("null") }
            val bytes = ROOT_KEY_BYTES + objectLevels + LEAF_BYTES + wideBytes + bytesOf(unit) * repeats
            return levels <= ConfigurationLimits.MAX_REMOTE_DEPTH &&
                keys <= ConfigurationLimits.MAX_REMOTE_KEYS &&
                bytes <= ConfigurationLimits.MAX_REMOTE_BYTES
        }

    private companion object {
        const val ROOT_MEMBERS: Int = 3
        const val ROOT_KEY_BYTES: Int = 12
        const val LEAF_BYTES: Int = 1
    }
}
