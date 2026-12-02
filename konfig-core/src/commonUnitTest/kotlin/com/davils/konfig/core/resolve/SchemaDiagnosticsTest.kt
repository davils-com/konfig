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

package com.davils.konfig.core.resolve

import com.davils.kaml.core.node.boolean
import com.davils.kaml.core.node.get
import com.davils.kaml.core.node.string
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kaml.document.pointer.at
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.configuration
import com.davils.konfig.core.diagnostic.ConfigLocation
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.SERVER_TEXT
import com.davils.konfig.core.fixture.Server
import com.davils.konfig.core.fixture.layerOf
import com.davils.konfig.core.fixture.linesOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.Codepoint
import io.kotest.property.arbitrary.alphanumeric
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

private const val SERVER_DEFINITION: String = $$"$defs"
private const val PROPERTIES: String = "properties"
private const val SECRET_KEYWORD: String = "x-konfig-secret"

private suspend fun rejected(text: String): Resolution.Rejected {
    val resolution = SERVER.resolver().resolve(listOf(layerOf(SERVER, text)))
    return resolution.shouldBeInstanceOf<Resolution.Rejected>()
}

class SchemaDiagnosticsTest : FunSpec({
    context("the schema of a definition") {
        test("marks secrets, restarts and merges and carries the defaults of the model") {
            val root = SERVER.schema.toYaml()
            val server = root[SERVER_DEFINITION]["com.davils.konfig.core.fixture.Server"].shouldNotBeNull()
            val database = root[SERVER_DEFINITION]["com.davils.konfig.core.fixture.Database"]
                .shouldNotBeNull()

            server.at(JsonPointer.of(PROPERTIES, "port", "x-konfig-requires-restart")).boolean() shouldBe true
            server.at(JsonPointer.of(PROPERTIES, "tokens", SECRET_KEYWORD)).boolean() shouldBe true
            server.at(JsonPointer.of(PROPERTIES, "keys", SECRET_KEYWORD)).boolean() shouldBe true
            server.at(JsonPointer.of(PROPERTIES, "routes", "x-konfig-merge", "by-key")).string() shouldBe "name"
            server.at(JsonPointer.of(PROPERTIES, "tags", "x-konfig-merge")).string() shouldBe "append"
            server.at(JsonPointer.of(PROPERTIES, "host", "default")).string() shouldBe "localhost"
            database.at(JsonPointer.of(PROPERTIES, "password", SECRET_KEYWORD)).boolean() shouldBe true
            server.at(JsonPointer.of(PROPERTIES, "database", "default", "password")).string() shouldBe "****"
        }
    }

    context("validation by the schema") {
        test("reports a wrong type at its exact pointer and location") {
            val diagnostic = rejected(linesOf("host: a", "database:", "  pool: many")).diagnostics.single()

            diagnostic.code shouldBe ConfigurationViolationCodes.TYPE
            diagnostic.pointer shouldBe JsonPointer.of("database", "pool")
            diagnostic.location shouldBe ConfigLocation(source = SERVER_TEXT, line = 3, column = 9)
        }

        test("reports a missing value and a constant that is not allowed at their pointers") {
            val missing = rejected(linesOf("routes:", "  - target: /")).diagnostics.single()
            val constant = rejected(linesOf("mode: Slow")).diagnostics.single()

            missing.code shouldBe ConfigurationViolationCodes.MISSING
            missing.pointer shouldBe JsonPointer.of("routes", "0")
            missing.location?.line shouldBe 2
            constant.code shouldBe ConfigurationViolationCodes.INVALID
            constant.pointer shouldBe JsonPointer.of("mode")
        }

        test("rejects a value the schema cannot decide within its steps and never counts it as valid") {
            val strict = configuration<Server>("server") { limits { maxSchemaSteps = 1L } }

            val resolution = strict.resolver().resolve(listOf(layerOf(strict, linesOf("host: a"))))

            val codes = resolution.shouldBeInstanceOf<Resolution.Rejected>().diagnostics.map { it.code }
            codes shouldContain ConfigurationViolationCodes.UNDECIDED
        }

        test("bounds its findings and says that more exist") {
            val text = "routes:\n" + "  - target: /\n".repeat(ConfigurationLimits.MAX_DIAGNOSTICS + 1)

            val diagnostics = rejected(text).diagnostics

            diagnostics.last().message shouldBe "Further findings of the schema are not reported"
        }

        test("never shows a secret that does not fit the schema") {
            checkAll(Arb.string(minSize = 6, maxSize = 24, codepoints = Codepoint.alphanumeric())) { generated ->
                val secret = "s3cret-$generated"
                val text = linesOf(
                    "database:",
                    "  password: {nested: \"$secret\"}",
                    "tokens:",
                    "  - [\"$secret\"]",
                    "keys:",
                    "  main: {value: \"$secret\"}",
                )

                val diagnostics = rejected(text).diagnostics

                diagnostics.forEach { diagnostic ->
                    diagnostic.toString() shouldNotContain secret
                    diagnostic.message shouldContain "secret"
                }
            }
        }
    }
})
