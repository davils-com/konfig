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

import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.kore.core.random.SecureEntropy
import kotlin.time.Clock

private const val SEPARATOR: Char = ':'
private const val HEAD: String = "h"
private const val GENERATIONS: String = "g"
private const val INDEX: String = "i"
private const val MIN_PARTS: Int = 4
private const val KIND_PART: Int = 2
private const val GENERATION_PART: Int = 3
private const val CONFIG: String = "c"
private const val STATE: String = "s"
private const val GENERATION_SEPARATOR: Char = '-'
private const val RADIX: Int = 36
private const val HEX: Int = 16
private const val RANDOM_LENGTH: Int = 16
private const val ZERO: Char = '0'

internal class KeyLayout(private val prefix: String, private val clock: Clock) {
    fun headOf(resource: Resource): String = baseOf(resource) + SEPARATOR + HEAD

    fun generationsOf(resource: Resource): String = baseOf(resource) + SEPARATOR + GENERATIONS + SEPARATOR

    fun generationPrefixOf(resource: Resource, generation: String): String =
        generationsOf(resource) + generation + SEPARATOR

    fun suffixOf(leaf: Leaf): String = leaf.tokens.joinToString(SEPARATOR.toString(), transform = KeyCodec::escaped)

    fun indexKeyOf(resource: Resource, generation: String, index: Int): String =
        baseOf(resource) + SEPARATOR + INDEX + SEPARATOR + generation + SEPARATOR + index

    fun tokensOf(suffix: String): List<String> =
        suffix.split(SEPARATOR).map { token -> KeyCodec.unescaped(token).orEmpty() }

    fun headOfBase(base: String): String = base + SEPARATOR + HEAD

    fun generationKeyOf(key: String): GenerationKey? {
        val split = key.removePrefix(prefix).split(SEPARATOR)
        val parts = split.takeIf { key.startsWith(prefix) }.orEmpty()
        val kind = parts.getOrNull(KIND_PART)
        val area = parts.firstOrNull()
        val isArea = area == CONFIG || area == STATE
        val isGeneration = parts.size >= MIN_PARTS && (kind == GENERATIONS || kind == INDEX) && isArea
        if (!isGeneration) return null
        return GenerationKey(base = prefix + area + SEPARATOR + parts[1], generation = parts[GENERATION_PART])
    }

    fun millisOf(generation: String): Long =
        generation.substringBefore(GENERATION_SEPARATOR).toLongOrNull(RADIX) ?: Long.MAX_VALUE

    fun generation(): String {
        val now = clock.now()
        val millis = now.toEpochMilliseconds().toString(RADIX)
        val random = SecureEntropy.nextLong().toULong()
        return "$millis$GENERATION_SEPARATOR${random.toString(HEX).padStart(RANDOM_LENGTH, ZERO)}"
    }

    fun now(): Long = clock.now().toEpochMilliseconds()

    fun resourceOf(key: String, area: ResourceArea): Resource? {
        val start = prefix + letterOf(area) + SEPARATOR
        val end = "$SEPARATOR$HEAD"
        val isHead = key.startsWith(start) && key.endsWith(end) && key.length > start.length + end.length
        val escaped = key.takeIf { isHead }?.substring(startIndex = start.length, endIndex = key.length - end.length)
        val name = escaped?.let(KeyCodec::unescaped)
        return name?.let { found -> Resource.parseOrNull(area, found) }
    }

    fun baseOf(resource: Resource): String {
        val name = KeyCodec.escaped(resource.name)
        return prefix + letterOf(resource.area) + SEPARATOR + name
    }

    private fun letterOf(area: ResourceArea): String = CONFIG.takeIf { area == ResourceArea.Config } ?: STATE
}
