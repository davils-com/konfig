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

import com.davils.kaml.core.model.YamlScalarStyle
import com.davils.kaml.core.model.YamlTag
import com.davils.kaml.core.node.YamlEntry
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.core.node.yamlNull
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.core.node.yamlSequence
import com.davils.kaml.core.node.yamlTagged
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private fun text(value: String): YamlNode = yamlScalar(value, YamlScalarStyle.DoubleQuoted)

class CanonicalJsonTest : FunSpec({
    context("a node") {
        test("becomes JSON with sorted keys") {
            val node = yamlMapping(
                listOf(
                    YamlEntry(key = text("b"), value = yamlScalar(NUMBER)),
                    YamlEntry(key = yamlNull(), value = yamlScalar(true)),
                    YamlEntry(key = text("a"), value = yamlSequence(listOf(yamlNull(), text("x")))),
                ),
            )
            CanonicalJson.compact(node) shouldBe """{"a":[null,"x"],"b":8080,"null":true}"""
            CanonicalJson.pretty(text("x")) shouldBe """"x"""" + "\n"
        }

        test("keeps numbers of JSON and quotes every other number") {
            CanonicalJson.compact(yamlTagged("0.5", YamlTag.FLOAT)) shouldBe "0.5"
            CanonicalJson.compact(yamlTagged("-12", YamlTag.INTEGER)) shouldBe "-12"
            CanonicalJson.compact(yamlTagged("0x1F", YamlTag.INTEGER)) shouldBe "\"0x1F\""
            CanonicalJson.compact(yamlTagged(".inf", YamlTag.FLOAT)) shouldBe "\".inf\""
            CanonicalJson.compact(text("12")) shouldBe "\"12\""
        }

        test("escapes every character that is not safe to show") {
            CanonicalJson.compact(text("a\u202Eb\u2028c")) shouldBe """"a\u202eb\u2028c""""
            CanonicalJson.compact(text("\uD83D\uDE42\n")) shouldBe """"\ud83d\ude42\n""""
        }
    }

    context("the grammar of JSON numbers") {
        test("takes numbers of JSON only") {
            listOf("0", "-0", "12", "1.5", "-1.5e10", "1E+2", "1e-2").forEach { number ->
                JsonNumbers.isNumber(number) shouldBe true
            }
            listOf("", "-", "01", "1.", "1.e2", ".5", "1e", "1e+", "+1", "0x1", "1 ").forEach { number ->
                JsonNumbers.isNumber(number) shouldBe false
            }
        }
    }
}) {
    private companion object {
        const val NUMBER: Int = 8080
    }
}
