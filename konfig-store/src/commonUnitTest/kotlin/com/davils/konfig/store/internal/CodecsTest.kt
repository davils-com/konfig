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

import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceStamp
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

private const val A_YAML: String = "a.yaml"

private const val CHUNK: Int = 4
private const val FIFTY_SIX: String = "abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq"
private const val THOUSAND: Int = 1_000
private const val QUOTED: String = """"quoted": 1"""

class CodecsTest : FunSpec({
    context("the digest") {
        test("matches the vectors of SHA-256") {
            Sha256.hex(ByteArray(0)) shouldBe "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
            ResourceStamp.of("abc").value shouldBe "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
            val long = ResourceStamp.of(FIFTY_SIX)
            long.value shouldBe "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1"
            ResourceStamp.of("a".repeat(THOUSAND)).value shouldBe
                "41edece42d63e8d9bf515a9ba6932e1c20cbc9f5a5d134645adb5db1b9737ea3"
            val unicode = ResourceStamp.of("Grüße 🙂")
            unicode.value shouldBe "6cd49fd74509cdf416e14ea1676496f877dcc11cef509523451724defbc54cf3"
            ResourceStamp.ABSENT.toString() shouldBe "absent"
        }
    }

    context("the keys") {
        test("escape every text into the grammar of keys and back") {
            checkAll(Arb.string()) { text ->
                val escaped = KeyCodec.escaped(text)
                escaped.all { character -> character.isLetterOrDigit() || character in ".-_$" } shouldBe true
                KeyCodec.unescaped(escaped) shouldBe text
            }
            KeyCodec.escaped("a:b/$") shouldBe "a$3Ab$2F$24"
        }

        test("refuse a broken escape and a character outside the grammar") {
            listOf("a$", "a$4", $$"a$G1", "a/b", "ä").forEach { text -> KeyCodec.unescaped(text) shouldBe null }
        }

        test("take a prefix of the grammar of at most the most characters") {
            KeyCodec.isPrefix("config:") shouldBe true
            KeyCodec.isPrefix("p".repeat(KeyCodec.MAX_PREFIX_LENGTH)) shouldBe true
            KeyCodec.isPrefix("p".repeat(KeyCodec.MAX_PREFIX_LENGTH + 1)) shouldBe false
            KeyCodec.isPrefix("") shouldBe false
            KeyCodec.isPrefix("a/b") shouldBe false
        }
    }

    context("the leaves") {
        val textLeaves = TextLeaves(CHUNK)

        test("flatten a mapping of plain keys and leave other values whole") {
            val (isRaw, leaves) = textLeaves.encoded(
                linesOf("a:", "  b: 1", "  c: {}", "d: [1, 2]", "e: !delete ''"),
                isRaw = false,
            )
            isRaw shouldBe false
            leaves.map { leaf -> leaf.tokens } shouldBe
                listOf(listOf("a", "b"), listOf("a", "c"), listOf("d"), listOf("e"))
            val decoded = textLeaves.decoded(isRaw = false, leaves = leaves).orEmpty()
            decoded shouldContain "b: 1"
            decoded shouldContain "!delete"
        }

        test("keep a text verbatim in chunks when it is no flat mapping") {
            val texts = listOf(
                "- 1",
                QUOTED,
                "!tagged {a: 1}",
                "a: [broken",
                "&anchor {a: 1}",
            ).map { line -> linesOf(line) }
            texts.forEach { text ->
                val (isRaw, leaves) = textLeaves.encoded(text, isRaw = false)
                isRaw shouldBe true
                textLeaves.decoded(isRaw = true, leaves = leaves.reversed()) shouldBe text
            }
            textLeaves.encoded("a: 1\n", isRaw = true).isRaw shouldBe true
            textLeaves.encoded("", isRaw = false).leaves shouldBe emptyList()
        }

        test("refuse leaves that do not add up") {
            textLeaves.decoded(
                isRaw = false,
                leaves = listOf(Leaf(listOf("a"), "1"), Leaf(listOf("a", "b"), "2")),
            ) shouldBe null
            textLeaves.decoded(
                isRaw = false,
                leaves = listOf(Leaf(listOf("a", "b"), "1"), Leaf(listOf("a"), "2")),
            ) shouldBe null
            textLeaves.decoded(isRaw = false, leaves = listOf(Leaf(listOf("a"), "[broken"))) shouldBe null
        }
    }

    context("the heads of generations") {
        test("read back what they wrote and refuse anything else") {
            val retired = listOf(
                Retired(generation = "a", count = 1, indexCount = 0),
                Retired(generation = "b", count = 2, indexCount = 1),
            )
            val head = GenerationHead(
                generation = "g",
                count = 2,
                stamp = ResourceStamp.of("x"),
                isRaw = true,
                indexCount = 0,
                retired = retired,
            )
            GenerationHead.parse(head.text) shouldBe head
            val mapped = GenerationHead(
                generation = "g",
                count = 0,
                stamp = ResourceStamp.ABSENT,
                isRaw = false,
                indexCount = 1,
                retired = emptyList(),
            )
            GenerationHead.parse(mapped.text) shouldBe mapped
            listOf(
                "",
                "g;1;s;m;0",
                "g;x;s;m;0;",
                ";1;s;m;0;",
                "g;-1;s;m;0;",
                "g;1;s;x;0;",
                "g;1;s;m;-1;",
                "g;1;s;m;0;a/1",
                "g;1;s;m;0;a",
                "g;1;s;m;0;/1/0",
                "g;1;s;m;0;a/x/0",
                "g;1;s;m;0;a/1/x",
            ).forEach { text -> GenerationHead.parse(text) shouldBe null }
        }
    }

    context("the names of resources") {
        test("follow their grammar and length") {
            Resource.isValid(ResourceArea.Config, "user/server.yaml") shouldBe true
            Resource.isValid(ResourceArea.Config, "system://shared/a.yaml") shouldBe true
            Resource.isValid(ResourceArea.State, "system://shared/a.yaml") shouldBe false
            Resource.isValid(ResourceArea.Config, "Bad Scheme://a") shouldBe false
            Resource.isValid(ResourceArea.Config, "a".repeat(StoreLimits.MAX_RESOURCE_NAME_LENGTH)) shouldBe true
            Resource.isValid(ResourceArea.Config, "a".repeat(StoreLimits.MAX_RESOURCE_NAME_LENGTH + 1)) shouldBe false
            listOf("", ".hidden", "a//b", "../a", "a/", "a b").forEach { name ->
                Resource.isValid(ResourceArea.Config, name) shouldBe false
                Resource.parseOrNull(ResourceArea.Config, name) shouldBe null
            }
        }

        test("resolve a location against a resource") {
            val base = config("user/server.yaml")
            ResourceNames.resolve(base, "base.yaml") shouldBe config("user/base.yaml")
            ResourceNames.resolve(base, "./more/../base.yaml") shouldBe config("user/base.yaml")
            ResourceNames.resolve(base, "/shared.yaml") shouldBe config("shared.yaml")
            ResourceNames.resolve(base, "../../outside.yaml") shouldBe null
            ResourceNames.resolve(base, "system://a.yaml") shouldBe config("system://a.yaml")
            ResourceNames.resolve(config("system://dir/a.yaml"), "b.yaml") shouldBe config("system://dir/b.yaml")
            ResourceNames.child(area = ResourceArea.Config, directory = "", name = A_YAML) shouldBe config(A_YAML)
            ResourceNames.child(
                area = ResourceArea.Config,
                directory = "d",
                name = A_YAML,
            ) shouldBe config("d/a.yaml")
        }

        test("describe themselves") {
            val resource = config("system://dir/a.yaml")
            resource.scheme shouldBe "system"
            resource.path shouldBe "dir/a.yaml"
            resource.directory shouldBe "dir"
            resource.fileName shouldBe A_YAML
            resource.toString() shouldBe "Config:system://dir/a.yaml"
            config(A_YAML).directory shouldBe ""
            (config(A_YAML) < config("b.yaml")) shouldBe true
        }
    }

    context("the labels of backups") {
        test("are not blank, not too long and hold no control character") {
            Labels.isValid("a") shouldBe true
            Labels.isValid("") shouldBe false
            Labels.isValid("a\u0007") shouldBe false
        }
    }
})
