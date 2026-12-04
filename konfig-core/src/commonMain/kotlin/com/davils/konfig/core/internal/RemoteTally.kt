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

import com.davils.konfig.core.ConfigurationLimits
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal class RemoteTally {
    private var keys: Int = 0

    private var bytes: Int = 0

    var refusal: String? = null
        private set

    fun fits(element: JsonElement): Boolean = fits(element, depth = 1)

    private fun fits(element: JsonElement, depth: Int): Boolean = when (element) {
        is JsonPrimitive -> counted(element.content)
        is JsonArray -> entered(depth) && itemsFit(element, depth)
        is JsonObject -> entered(depth) && membersFit(element, depth)
    }

    private fun itemsFit(array: JsonArray, depth: Int): Boolean =
        array.all { item -> isKept() && fits(item, depth + 1) }

    private fun membersFit(members: JsonObject, depth: Int): Boolean =
        members.entries.all { (key, value) -> isKept() && counted(key) && fits(value, depth + 1) }

    private fun entered(depth: Int): Boolean {
        val isShallow = depth <= ConfigurationLimits.MAX_REMOTE_DEPTH
        if (!isShallow) refusal = TOO_DEEP
        return isShallow
    }

    private fun isKept(): Boolean {
        keys++
        val isFew = keys <= ConfigurationLimits.MAX_REMOTE_KEYS
        if (!isFew) refusal = TOO_MANY_KEYS
        return isFew
    }

    private fun counted(text: String): Boolean {
        val left = ConfigurationLimits.MAX_REMOTE_BYTES - bytes
        val size = sizeOf(text, left)
        val isSmall = size <= left
        if (isSmall) bytes += size
        if (!isSmall) refusal = TOO_LARGE
        return isSmall
    }

    private fun sizeOf(text: String, left: Int): Int {
        if (text.length > left) return Int.MAX_VALUE
        return text.encodeToByteArray().size
    }

    private companion object {
        const val TOO_DEEP: String =
            "The merge patch nests deeper than ${ConfigurationLimits.MAX_REMOTE_DEPTH} levels"

        const val TOO_MANY_KEYS: String =
            "The merge patch holds more than ${ConfigurationLimits.MAX_REMOTE_KEYS} members and items"

        const val TOO_LARGE: String =
            "The keys and values of the merge patch hold more than ${ConfigurationLimits.MAX_REMOTE_BYTES} bytes"
    }
}
