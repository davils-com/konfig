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

internal object Words {
    private const val SEPARATOR: Char = '_'

    private const val DOUBLE_SEPARATOR: String = "__"

    fun wordOf(name: String): String = buildString {
        name.forEachIndexed { index, character ->
            val previous = name.getOrNull(index - 1)
            val isBoundary = isUpper(character) && previous != null && (isLower(previous) || isDigit(previous))
            if (isBoundary) append(SEPARATOR)
            append(upperOf(character))
        }
    }

    fun isValidWord(word: String): Boolean {
        val isFramed = word.isNotEmpty() && !word.startsWith(SEPARATOR) && !word.endsWith(SEPARATOR)
        return isFramed && DOUBLE_SEPARATOR !in word
    }

    fun isValidPrefix(prefix: String): Boolean {
        val first = prefix.firstOrNull() ?: return false
        val isAlphabet = prefix.all { character -> isUpper(character) || isDigit(character) || character == SEPARATOR }
        return isUpper(first) && isAlphabet && !prefix.endsWith(SEPARATOR) && DOUBLE_SEPARATOR !in prefix
    }

    private fun upperOf(character: Char): Char {
        if (isLower(character)) return character.uppercaseChar()
        return character.takeIf { isUpper(character) || isDigit(character) } ?: SEPARATOR
    }

    private fun isUpper(character: Char): Boolean = character in 'A'..'Z'

    private fun isLower(character: Char): Boolean = character in 'a'..'z'

    private fun isDigit(character: Char): Boolean = character in '0'..'9'
}
