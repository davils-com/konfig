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

package com.davils.konfig.core.document

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.configuration
import com.davils.konfig.core.diagnostic.ConfigLocation
import com.davils.konfig.core.fixture.Database
import com.davils.konfig.core.fixture.Drawing
import com.davils.konfig.core.fixture.Required
import com.davils.konfig.core.fixture.Route
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.SERVER_TEXT
import com.davils.konfig.core.fixture.Server
import com.davils.konfig.core.fixture.Shaped
import com.davils.konfig.core.fixture.Strict
import com.davils.konfig.core.fixture.documentOf
import com.davils.konfig.core.fixture.linesOf
import com.davils.konfig.core.fixture.templateOf
import com.davils.konfig.core.fixture.textOf
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.core.secret.Secret
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

private const val INCLUDE_TEXT: String = $$"$include:"
private const val HOST_A_TEXT: String = "host: a\n"
private const val DATABASE_TEXT: String = "database"
private const val SERVER_ID: String = "server"
private const val HOST_TEXT: String = "host: "
private const val LABELS_TEXT: String = "labels:"
private const val HOST_A_TEXT_2: String = "host: a"
private const val VERSION_1_TEXT: String = $$"$version: 1"
private const val PORT_1_TEXT: String = "port: 1"
private const val HOST_B_TEXT: String = "host: b"

private const val SMALL: Int = 32
private const val VERSIONED: String = $$"$version: 2\nhost: a\n"

private val ORIGIN: ConfigOrigin.Document = ConfigOrigin.Document(SERVER_TEXT, ConfigScope.User)
private val VERSIONED_SERVER = configuration<Server>(SERVER_ID) {
    version = 2
    migration(from = 1) { up { } }
}

private fun failureOf(text: String, definition: ConfigDefinition<*> = SERVER) =
    ConfigDocuments.parse(definition, ORIGIN, text).shouldBeInstanceOf<DocumentParsing.Failed>()

class ConfigDocumentsTest : FunSpec({
    context("parse") {
        test("reads the content, the version and the includes of a text") {
            val text = linesOf(
                $$"$version: 2",
                INCLUDE_TEXT,
                "  - shared.yaml",
                "  - path: db.yaml",
                "    at: /database",
            ) +
                "    optional: true\nhost: a\n"

            val document = documentOf(VERSIONED_SERVER, text)

            document.version shouldBe 2
            document.storedVersion shouldBe 2
            document.isNewer shouldBe false
            document.content shouldBe documentOf(SERVER, HOST_A_TEXT).content
            document.includes shouldContainExactly listOf(
                ConfigInclude("shared.yaml", isOptional = false, at = JsonPointer.ROOT),
                ConfigInclude("db.yaml", isOptional = true, at = JsonPointer.of(DATABASE_TEXT)),
            )
            document.text shouldBe text
            document.toString() shouldBe "ConfigDocument(Document(\"server.yaml\", scope=user), version=2)"
            document.includes.first().toString() shouldContain "shared.yaml"
        }

        test("takes the unversioned version for a text without a version and knows a newer one") {
            val unversioned = configuration<Server>(SERVER_ID) {
                version = 2
                unversioned = 1
                migration(from = 1) { up { } }
            }

            documentOf(unversioned, HOST_A_TEXT).storedVersion shouldBe 1
            documentOf(VERSIONED_SERVER, HOST_A_TEXT).storedVersion shouldBe 2
            documentOf(SERVER, VERSIONED).isNewer shouldBe true
        }

        test("reads an empty text as an empty mapping") {
            documentOf(SERVER, "").content shouldBe yamlMapping(emptyList())
            documentOf(SERVER, "# only a comment\n").includes.shouldBeEmpty()
        }

        test("refuses malformed YAML with its location") {
            val diagnostic = failureOf("host: a\n  port: [1\n").diagnostics.first()

            diagnostic.code shouldBe ConfigurationViolationCodes.SYNTAX
            diagnostic.location?.source shouldBe SERVER_TEXT
            diagnostic.message shouldBe "The text is no valid YAML"
        }

        test("refuses a text that holds no mapping, a malformed version or malformed includes") {
            val cases = mapOf(
                "- a\n- b\n" to ConfigurationViolationCodes.NOT_A_MAPPING,
                $$"$version: zero\n" to ConfigurationViolationCodes.VERSION,
                $$"$version: 0\n" to ConfigurationViolationCodes.VERSION,
                $$"$include: shared.yaml\n" to ConfigurationViolationCodes.INCLUDE,
                $$"$include:\n  - [a]\n" to ConfigurationViolationCodes.INCLUDE,
                linesOf(INCLUDE_TEXT, "  - path: a", "    at: nopointer") to ConfigurationViolationCodes.INCLUDE,
                linesOf(INCLUDE_TEXT, "  - path: a", "    optional: maybe") to ConfigurationViolationCodes.INCLUDE,
                $$"$include:\n  - at: /a\n" to ConfigurationViolationCodes.INCLUDE,
                $$"$include:\n  - ~\n" to ConfigurationViolationCodes.INCLUDE,
                linesOf("a: 1", "---", "b: 2") to ConfigurationViolationCodes.TOO_LARGE,
            )

            cases.forEach { (text, code) ->
                val failure = failureOf(text)
                failure.diagnostics.single().code shouldBe code
                failure.isTooLarge shouldBe (code == ConfigurationViolationCodes.TOO_LARGE)
            }
        }

        test("takes as many includes as allowed and refuses one more") {
            val limited = configuration<Server>(SERVER_ID) { limits { maxIncludes = 2 } }
            val atLimit = $$"$include: [a.yaml, b.yaml]\n"
            val beyond = $$"$include: [a.yaml, b.yaml, c.yaml]\n"

            documentOf(limited, atLimit).includes.size shouldBe 2
            failureOf(beyond, limited).diagnostics.single().code shouldBe ConfigurationViolationCodes.INCLUDE
        }

        test("takes a text up to the longest allowed and refuses a longer one before parsing it") {
            val limited = configuration<Server>(SERVER_ID) { limits { maxTextLength = SMALL } }
            val atLimit = HOST_TEXT + "a".repeat(SMALL - HOST_TEXT.length)

            documentOf(limited, atLimit).text.length shouldBe SMALL
            val failure = failureOf(atLimit + "a", limited)
            failure.isTooLarge shouldBe true
            failure.diagnostics.single().location shouldBe null
            failure.toString() shouldBe "Failed(diagnostics=1)"
        }

        test("refuses a text nested deeper than allowed") {
            val limited = configuration<Server>(SERVER_ID) { limits { maxDepth = 3 } }

            documentOf(
                limited,
                "labels:\n  a: b\n",
            ).content.shouldBeInstanceOf<YamlNode.Mapping>()
            failureOf(
                linesOf(LABELS_TEXT, "  a:", "    b: c"),
                limited,
            ).isTooLarge shouldBe true
        }

        test("locates a value or its nearest parent") {
            val document =
                documentOf(
                    SERVER,
                    linesOf(HOST_A_TEXT_2, "database:", "  pool: 2"),
                )

            document.locationOf(
                JsonPointer.of(DATABASE_TEXT, "pool"),
            ) shouldBe ConfigLocation(source = SERVER_TEXT, line = 3, column = 9)
            document.locationOf(
                JsonPointer.of(DATABASE_TEXT, "user"),
            ) shouldBe ConfigLocation(source = SERVER_TEXT, line = 3, column = 3)
            document.locationOf(JsonPointer.of("host")).toString() shouldBe "server.yaml:1:7"
        }

        test("never fails with an exception and never shows the text in a diagnostic") {
            checkAll(Arb.string(maxSize = 64)) { text ->
                val parsing = ConfigDocuments.parse(SERVER, ORIGIN, "marker-$text")

                val failed = parsing as? DocumentParsing.Failed
                val shown = failed?.run { diagnostics.joinToString() }.orEmpty()
                shown shouldNotContain "marker-"
            }
        }
    }

    context("render") {
        test("edits a text so that its comments and layout stay") {
            val document =
                documentOf(
                    SERVER,
                    linesOf("# head", VERSION_1_TEXT, "host: a # inline", "", PORT_1_TEXT),
                )
            val content = documentOf(
                SERVER,
                linesOf(HOST_B_TEXT, PORT_1_TEXT, "ratio: 2.5"),
            ).content

            val text = textOf(SERVER, document, content)

            text shouldBe linesOf("# head", VERSION_1_TEXT, "host: b # inline", "", PORT_1_TEXT, "ratio: 2.5")
        }

        test("adds the version to a text without one and keeps its includes") {
            val document = documentOf(SERVER, $$"$include: [a.yaml]\nhost: a\n")
            val plain = documentOf(SERVER, HOST_A_TEXT)
            val marked = documentOf(SERVER, "---\nhost: a\n")

            textOf(SERVER, plain, plain.content) shouldBe $$"$version: 1\nhost: a\n"
            textOf(
                definition = SERVER,
                document = document,
                content = document.content,
                version = 1,
            ) shouldContain INCLUDE_TEXT
            textOf(SERVER, marked, marked.content) shouldContain VERSION_1_TEXT
        }

        test("writes a new text when there is none") {
            textOf(SERVER, null, documentOf(SERVER, HOST_A_TEXT).content) shouldBe $$"$version: 1\nhost: a\n"
        }
    }

    context("templates") {
        test("render the defaults with their comments and every secret redacted") {
            val template = templateOf(
                SERVER,
                Server(
                    database = Database(password = Secret("hunter2")),
                ),
            )

            template shouldContain $$"$version: 1\n"
            template shouldContain "# The name the server answers to\nhost: localhost\n"
            template shouldContain "  # The user the server logs in as\n  user: app\n"
            template shouldContain "password: \"****\""
            template shouldNotContain "hunter2"
        }

        test("derive the defaults of the model and list the required properties without inventing values") {
            val required = configuration<Required>("required")

            val derived = templateOf(SERVER)
            val template = templateOf(required)

            derived shouldContain "port: 8080"
            template shouldBe linesOf(
                "# Required, without a default: /name, /size, /kind",
                VERSION_1_TEXT,
                "optional: 3",
            )
        }

        test("leave out what cannot be derived") {
            val sealed = configuration<Drawing>("drawing")

            templateOf(sealed) shouldBe $$"# Required, without a default: /shape\n$version: 1\n"
        }
    }

    context("edges") {
        test("reads a null document as empty, refuses composing failures and ignores warnings") {
            documentOf(SERVER, "~\n").content shouldBe yamlMapping(emptyList())
            failureOf("host: a\nhost: b\n").diagnostics.single().code shouldBe ConfigurationViolationCodes.SYNTAX
            failureOf("host: *missing\n").diagnostics.single().code shouldBe ConfigurationViolationCodes.SYNTAX
            documentOf(
                SERVER,
                linesOf("%FUTURE directive", "---", HOST_A_TEXT_2),
            ).version shouldBe null
            failureOf($$"$version: $${ConfigurationLimits.MAX_VERSION + 1}\n").diagnostics.single().code shouldBe
                ConfigurationViolationCodes.VERSION
        }

        test("shows a document without a version and locates in an empty one") {
            val empty = documentOf(SERVER, "")

            documentOf(SERVER, HOST_A_TEXT).toString() shouldContain "version=none"
            empty.locationOf(JsonPointer.of("host")) shouldBe ConfigLocation(source = SERVER_TEXT, line = 1, column = 1)
            ConfigInclude("a", isOptional = false, at = JsonPointer.ROOT).hashCode() shouldBe
                ConfigInclude("a", isOptional = false, at = JsonPointer.ROOT).hashCode()
        }

        test("keeps a directive, falls back when the version does not fit and when the text cannot be edited") {
            val directed =
                documentOf(
                    SERVER,
                    linesOf("%YAML 1.2", "---", HOST_A_TEXT_2),
                )
            val limited = configuration<Server>(SERVER_ID) { limits { maxTextLength = SMALL } }
            val full = documentOf(limited, HOST_TEXT + "a".repeat(SMALL - HOST_TEXT.length))
            val aliased =
                documentOf(
                    SERVER,
                    linesOf("host: &h a", LABELS_TEXT, "  x: *h"),
                )

            textOf(SERVER, directed, documentOf(SERVER, "host: b\n").content) shouldContain HOST_B_TEXT
            textOf(limited, full, documentOf(limited, "host: b\n").content) shouldContain HOST_B_TEXT
            textOf(
                SERVER,
                aliased,
                documentOf(
                    SERVER,
                    linesOf(HOST_B_TEXT, LABELS_TEXT, "  x: a"),
                ).content,
            ) shouldContain
                HOST_B_TEXT
        }

        test("templates comment list items and map values and leave out a record they cannot fill") {
            val server = Server(
                routes = listOf(Route(name = "r")),
                labels = mapOf("k" to "v"),
            )

            templateOf(SERVER, server) shouldContain "labels:\n  k: v\n"
            templateOf(
                configuration<Shaped>(
                    "shaped",
                ),
            ) shouldBe
                linesOf("# Required, without a default: /list, /map, /record, /letter", $$"$version: 1", "optional: 3")
            templateOf(configuration<Strict>("strict")) shouldBe
                $$"# Required, without a default: /inner\n$version: 1\n"
        }
    }
})
