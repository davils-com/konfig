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

private const val ESCAPE: Char = '$'
private const val HEX: String = "0123456789ABCDEF"
private const val PLAIN: String = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.-_"
private const val BYTE_MASK: Int = 0xFF
private const val NIBBLE_BITS: Int = 4
private const val NIBBLE_MASK: Int = 0x0F
private const val ESCAPE_LENGTH: Int = 3
private const val RADIX: Int = 16
private const val MAX_ASCII: Int = 0x80
private const val SEPARATOR: Char = ':'

internal object KeyCodec {
    const val MAX_PREFIX_LENGTH: Int = 64

    fun isPrefix(prefix: String): Boolean = prefix.length in 1..MAX_PREFIX_LENGTH &&
        prefix.all { character -> character in PLAIN || character == SEPARATOR }

    fun escaped(text: String): String = buildString {
        text.encodeToByteArray().forEach { byte ->
            val code = byte.toInt() and BYTE_MASK
            val character = code.toChar()
            val isPlain = code < MAX_ASCII && character in PLAIN
            if (isPlain) append(character)
            if (!isPlain) {
                append(ESCAPE)
                append(HEX[code shr NIBBLE_BITS])
                append(HEX[code and NIBBLE_MASK])
            }
        }
    }

    fun unescaped(text: String): String? {
        val bytes = mutableListOf<Byte>()
        var index = 0
        while (index < text.length) {
            val character = text[index]
            val step = ESCAPE_LENGTH.takeIf { character == ESCAPE } ?: 1
            val byte = byteAt(text, index, character) ?: return null
            bytes += byte
            index += step
        }
        return bytes.toByteArray().decodeToString()
    }

    private fun byteAt(text: String, index: Int, character: Char): Byte? {
        if (character != ESCAPE) return character.code.toByte().takeIf { character in PLAIN }
        val digits = text.substring(
            startIndex = index + 1,
            endIndex = minOf(a = index + ESCAPE_LENGTH, b = text.length),
        )
        val isHex = digits.length == 2 && digits.all { digit -> digit in HEX }
        val code = digits.takeIf { isHex }?.toInt(RADIX)
        return code?.toByte()
    }
}
