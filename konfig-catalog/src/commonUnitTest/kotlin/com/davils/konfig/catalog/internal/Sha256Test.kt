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

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val FIFTY_SIX: String = "abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq"
private const val THOUSAND: Int = 1_000

private fun hexOf(text: String): String = Sha256.hex(text.encodeToByteArray())

class Sha256Test : FunSpec({
    context("the digest") {
        test("matches the vectors of SHA-256") {
            Sha256.hex(ByteArray(0)) shouldBe "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
            hexOf("abc") shouldBe "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
            hexOf(FIFTY_SIX) shouldBe "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1"
            hexOf("a".repeat(THOUSAND)) shouldBe "41edece42d63e8d9bf515a9ba6932e1c20cbc9f5a5d134645adb5db1b9737ea3"
            hexOf("Grüße 🙂") shouldBe "6cd49fd74509cdf416e14ea1676496f877dcc11cef509523451724defbc54cf3"
        }
    }
})
