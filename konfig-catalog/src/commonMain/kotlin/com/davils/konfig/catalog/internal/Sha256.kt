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

package com.davils.konfig.catalog.internal

private const val BLOCK_BYTES: Int = 64
private const val LENGTH_BYTES: Int = 8
private const val WORDS: Int = 64
private const val BYTE_BITS: Int = 8
private const val WORD_BYTES: Int = 4
private const val BYTE_MASK: Int = 0xFF
private const val PADDING: Byte = 0x80.toByte()
private const val HEX_DIGITS: String = "0123456789abcdef"
private const val NIBBLE_BITS: Int = 4
private const val NIBBLE_MASK: Int = 0x0F
private const val SCHEDULE_FROM: Int = 16
private const val SHIFT_SIGMA0_A: Int = 7
private const val SHIFT_SIGMA0_B: Int = 18
private const val SHIFT_SIGMA0_C: Int = 3
private const val SHIFT_SIGMA1_A: Int = 17
private const val SHIFT_SIGMA1_B: Int = 19
private const val SHIFT_SIGMA1_C: Int = 10
private const val ROTATE_E_A: Int = 6
private const val ROTATE_E_B: Int = 11
private const val ROTATE_E_C: Int = 25
private const val ROTATE_A_A: Int = 2
private const val ROTATE_A_B: Int = 13
private const val ROTATE_A_C: Int = 22
private const val LAG_2: Int = 2
private const val LAG_7: Int = 7
private const val LAG_15: Int = 15
private const val A: Int = 0
private const val B: Int = 1
private const val C: Int = 2
private const val D: Int = 3
private const val E: Int = 4
private const val F: Int = 5
private const val G: Int = 6
private const val H: Int = 7

private val INITIAL: IntArray = intArrayOf(
    0x6a09e667u.toInt(),
    0xbb67ae85u.toInt(),
    0x3c6ef372u.toInt(),
    0xa54ff53au.toInt(),
    0x510e527fu.toInt(),
    0x9b05688cu.toInt(),
    0x1f83d9abu.toInt(),
    0x5be0cd19u.toInt(),
)

private val ROUNDS: IntArray = intArrayOf(
    0x428a2f98u.toInt(), 0x71374491u.toInt(), 0xb5c0fbcfu.toInt(), 0xe9b5dba5u.toInt(),
    0x3956c25bu.toInt(), 0x59f111f1u.toInt(), 0x923f82a4u.toInt(), 0xab1c5ed5u.toInt(),
    0xd807aa98u.toInt(), 0x12835b01u.toInt(), 0x243185beu.toInt(), 0x550c7dc3u.toInt(),
    0x72be5d74u.toInt(), 0x80deb1feu.toInt(), 0x9bdc06a7u.toInt(), 0xc19bf174u.toInt(),
    0xe49b69c1u.toInt(), 0xefbe4786u.toInt(), 0x0fc19dc6u.toInt(), 0x240ca1ccu.toInt(),
    0x2de92c6fu.toInt(), 0x4a7484aau.toInt(), 0x5cb0a9dcu.toInt(), 0x76f988dau.toInt(),
    0x983e5152u.toInt(), 0xa831c66du.toInt(), 0xb00327c8u.toInt(), 0xbf597fc7u.toInt(),
    0xc6e00bf3u.toInt(), 0xd5a79147u.toInt(), 0x06ca6351u.toInt(), 0x14292967u.toInt(),
    0x27b70a85u.toInt(), 0x2e1b2138u.toInt(), 0x4d2c6dfcu.toInt(), 0x53380d13u.toInt(),
    0x650a7354u.toInt(), 0x766a0abbu.toInt(), 0x81c2c92eu.toInt(), 0x92722c85u.toInt(),
    0xa2bfe8a1u.toInt(), 0xa81a664bu.toInt(), 0xc24b8b70u.toInt(), 0xc76c51a3u.toInt(),
    0xd192e819u.toInt(), 0xd6990624u.toInt(), 0xf40e3585u.toInt(), 0x106aa070u.toInt(),
    0x19a4c116u.toInt(), 0x1e376c08u.toInt(), 0x2748774cu.toInt(), 0x34b0bcb5u.toInt(),
    0x391c0cb3u.toInt(), 0x4ed8aa4au.toInt(), 0x5b9cca4fu.toInt(), 0x682e6ff3u.toInt(),
    0x748f82eeu.toInt(), 0x78a5636fu.toInt(), 0x84c87814u.toInt(), 0x8cc70208u.toInt(),
    0x90befffau.toInt(), 0xa4506cebu.toInt(), 0xbef9a3f7u.toInt(), 0xc67178f2u.toInt(),
)

internal object Sha256 {
    fun hex(bytes: ByteArray): String {
        val state = INITIAL.copyOf()
        val padded = padded(bytes)
        val words = IntArray(WORDS)
        for (block in 0 until padded.size / BLOCK_BYTES) {
            compress(state = state, words = words, bytes = padded, offset = block * BLOCK_BYTES)
        }
        return buildString {
            state.forEach { word -> appendWord(word) }
        }
    }

    private fun padded(bytes: ByteArray): ByteArray {
        val total = (bytes.size + 1 + LENGTH_BYTES + BLOCK_BYTES - 1) / BLOCK_BYTES * BLOCK_BYTES
        val padded = bytes.copyOf(total)
        padded[bytes.size] = PADDING
        val bits = bytes.size.toLong() * BYTE_BITS
        for (index in 0 until LENGTH_BYTES) {
            val shift = (LENGTH_BYTES - 1 - index) * BYTE_BITS
            padded[total - LENGTH_BYTES + index] = (bits ushr shift).toByte()
        }
        return padded
    }

    private fun compress(state: IntArray, words: IntArray, bytes: ByteArray, offset: Int) {
        for (index in 0 until SCHEDULE_FROM) {
            words[index] = wordAt(bytes, offset + index * WORD_BYTES)
        }
        for (index in SCHEDULE_FROM until WORDS) {
            words[index] = scheduled(words, index)
        }
        val working = state.copyOf()
        for (index in 0 until WORDS) {
            round(working, ROUNDS[index] + words[index])
        }
        for (index in working.indices) {
            state[index] += working[index]
        }
    }

    private fun scheduled(words: IntArray, index: Int): Int {
        val early = words[index - LAG_15]
        val late = words[index - LAG_2]
        val sigma0 = early.rotateRight(SHIFT_SIGMA0_A) xor early.rotateRight(SHIFT_SIGMA0_B) xor
            (early ushr SHIFT_SIGMA0_C)
        val sigma1 = late.rotateRight(SHIFT_SIGMA1_A) xor late.rotateRight(SHIFT_SIGMA1_B) xor
            (late ushr SHIFT_SIGMA1_C)
        return words[index - SCHEDULE_FROM] + sigma0 + words[index - LAG_7] + sigma1
    }

    private fun round(working: IntArray, input: Int) {
        val a = working[A]
        val b = working[B]
        val c = working[C]
        val d = working[D]
        val e = working[E]
        val f = working[F]
        val g = working[G]
        val h = working[H]
        val sum1 = e.rotateRight(ROTATE_E_A) xor e.rotateRight(ROTATE_E_B) xor e.rotateRight(ROTATE_E_C)
        val chosen = e and f
        val others = e.inv() and g
        val first = h + sum1 + (chosen xor others) + input
        val sum0 = a.rotateRight(ROTATE_A_A) xor a.rotateRight(ROTATE_A_B) xor a.rotateRight(ROTATE_A_C)
        val ab = a and b
        val ac = a and c
        val bc = b and c
        val second = sum0 + (ab xor ac xor bc)
        working[H] = g
        working[G] = f
        working[F] = e
        working[E] = d + first
        working[D] = c
        working[C] = b
        working[B] = a
        working[A] = first + second
    }

    private fun wordAt(bytes: ByteArray, offset: Int): Int {
        var word = 0
        for (index in 0 until WORD_BYTES) {
            val shifted = word shl BYTE_BITS
            word = shifted or (bytes[offset + index].toInt() and BYTE_MASK)
        }
        return word
    }

    private fun StringBuilder.appendWord(word: Int) {
        for (nibble in WORD_BYTES * 2 - 1 downTo 0) {
            val shift = nibble * NIBBLE_BITS
            val digit = word ushr shift and NIBBLE_MASK
            append(HEX_DIGITS[digit])
        }
    }
}
