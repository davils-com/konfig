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
package com.davils.konfig.store.internal

import com.davils.konfig.store.storage.ResourceStamp

private const val FIELD: Char = ';'
private const val LIST: Char = ','
private const val PART: Char = '/'
private const val RAW: String = "r"
private const val MAPPED: String = "m"
private const val FIELDS: Int = 6
private const val PARTS: Int = 3
private const val STAMP_FIELD: Int = 2
private const val MODE_FIELD: Int = 3
private const val INDEX_FIELD: Int = 4
private const val RETIRED_FIELD: Int = 5

internal data class GenerationHead(
    val generation: String,
    val count: Int,
    val stamp: ResourceStamp,
    val isRaw: Boolean,
    val indexCount: Int,
    val retired: List<Retired>,
) {
    val own: Retired get() = Retired(generation = generation, count = count, indexCount = indexCount)

    val text: String
        get() = listOf(
            generation,
            count,
            stamp.value,
            RAW.takeIf { isRaw } ?: MAPPED,
            indexCount,
            retired.joinToString(LIST.toString(), transform = Retired::text),
        ).joinToString(FIELD.toString())

    companion object {
        fun parse(text: String): GenerationHead? {
            val fields = text.split(FIELD)
            val count = fields.getOrNull(1)?.let(::countOf)
            val indexCount = fields.getOrNull(INDEX_FIELD)?.let(::countOf)
            val retired = fields.getOrNull(RETIRED_FIELD)?.let(::retiredOf)
            val mode = fields.getOrNull(MODE_FIELD)
            val isValid = fields.size == FIELDS && fields[0].isNotEmpty() && (mode == RAW || mode == MAPPED)
            val isComplete = count != null && indexCount != null && retired != null
            if (!isValid || !isComplete) return null
            return GenerationHead(
                generation = fields[0],
                count = count,
                stamp = ResourceStamp(fields[STAMP_FIELD]),
                isRaw = mode == RAW,
                indexCount = indexCount,
                retired = retired,
            )
        }

        private fun countOf(text: String): Int? = text.toIntOrNull()?.takeIf { found -> found >= 0 }

        private fun retiredOf(text: String): List<Retired>? {
            val entries = text.split(LIST).filter(String::isNotEmpty)
            val parsed = entries.map(::retiredEntryOf)
            return parsed.filterNotNull().takeIf { found -> found.size == parsed.size }
        }

        private fun retiredEntryOf(text: String): Retired? {
            val parts = text.split(PART)
            val count = parts.getOrNull(1)?.let(::countOf)
            val indexCount = parts.getOrNull(2)?.let(::countOf)
            val isValid = parts.size == PARTS && parts[0].isNotEmpty() && count != null && indexCount != null
            if (!isValid) return null
            return Retired(generation = parts[0], count = count, indexCount = indexCount)
        }
    }
}
