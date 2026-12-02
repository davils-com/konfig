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

package com.davils.konfig.catalog

import com.davils.konfig.catalog.fixture.APPLICATION
import com.davils.konfig.catalog.fixture.GATEWAY
import com.davils.konfig.catalog.fixture.GATEWAY_ID
import com.davils.konfig.catalog.fixture.GOLDEN_DEFAULTS
import com.davils.konfig.catalog.fixture.GOLDEN_DOCUMENTATION
import com.davils.konfig.catalog.fixture.GOLDEN_INDEX
import com.davils.konfig.catalog.fixture.GOLDEN_LOCK
import com.davils.konfig.catalog.fixture.GOLDEN_SCHEMA_COMPACT
import com.davils.konfig.catalog.fixture.GOLDEN_SCHEMA_NORMALIZED_SHA256
import com.davils.konfig.catalog.fixture.GOLDEN_SCHEMA_SHA256
import com.davils.konfig.catalog.fixture.Gateway
import com.davils.konfig.catalog.fixture.HOSTILE
import com.davils.konfig.catalog.fixture.HOSTILE_COMMENT
import com.davils.konfig.catalog.fixture.HOSTILE_DEFAULT
import com.davils.konfig.catalog.fixture.Mode
import com.davils.konfig.catalog.fixture.VAULT
import com.davils.konfig.catalog.fixture.Vault
import com.davils.konfig.catalog.fixture.hashOf
import com.davils.konfig.catalog.internal.Markdown
import com.davils.konfig.core.secret.Secret
import com.davils.kore.testing.isSafeToShow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.property.Arb
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val MARKER: String = "s3cr3t-"
private const val HOSTILE_SCHEMA: String = "hostile/v1/hostile.schema.json"
private const val HOSTILE_DOCUMENTATION: String = "hostile/v1/hostile.md"
private const val MAX_SECRETS: Int = 3
private const val ESCAPED_BAR: String = """\|"""

private val gatewayPlan: ExportPlan = catalog(APPLICATION) { entry(GATEWAY) }.plan()

class ExportTest : FunSpec({
    context("the export") {
        test("renders the golden files of a definition") {
            val export = gatewayPlan.export
            export.paths shouldContainExactly listOf(
                CatalogPaths.defaultsOf(GATEWAY_ID, 1),
                CatalogPaths.schemaOf(GATEWAY_ID, 1),
                CatalogPaths.documentationOf(GATEWAY_ID, 1),
                CatalogPaths.INDEX,
                CatalogPaths.LOCK,
            )
            export[CatalogPaths.defaultsOf(GATEWAY_ID, 1)] shouldBe GOLDEN_DEFAULTS
            val schema = export[CatalogPaths.schemaOf(GATEWAY_ID, 1)].orEmpty()
            hashOf(schema) shouldBe GOLDEN_SCHEMA_SHA256
            Json.parseToJsonElement(schema).toString() shouldBe GOLDEN_SCHEMA_COMPACT
            schema shouldContain Mode.Safe.name
            schema.lines().take(
                SCHEMA_HEAD,
            ) shouldContainExactly listOf("{", $$"""    "$defs": {""", """        "Gateway": {""")
            export[CatalogPaths.documentationOf(GATEWAY_ID, 1)] shouldBe GOLDEN_DOCUMENTATION
            export[CatalogPaths.INDEX] shouldBe GOLDEN_INDEX
            export[CatalogPaths.LOCK] shouldBe GOLDEN_LOCK
            export["missing"] shouldBe null
            GOLDEN_LOCK shouldContain GOLDEN_SCHEMA_NORMALIZED_SHA256
            GOLDEN_LOCK shouldNotContain GOLDEN_SCHEMA_SHA256
        }

        test("renders the same bytes every time") {
            val again = catalog(APPLICATION) { entry(GATEWAY) }.plan()
            again.export shouldBe gatewayPlan.export
            again.export.hashCode() shouldBe gatewayPlan.export.hashCode()
            again.export.toString() shouldBe "CatalogExport(files=5)"
            again.export.files[0].toString() shouldBe
                "CatalogFile(gateway/v1/gateway.yaml, ${GOLDEN_DEFAULTS.length} chars)"
            again.export.files[0].hashCode() shouldBe gatewayPlan.export.files[0].hashCode()
            again.export shouldNotBe again.export.files
            again.export.files[0] shouldNotBe again.export
        }

        test("orders the entries by id and lists the retired ids") {
            val plan = catalog(APPLICATION) {
                entry(VAULT)
                entry(GATEWAY, owner = "com.example.gateway")
                retire("zeta")
                retire("alpha")
            }.plan()
            val index = Json.parseToJsonElement(plan.export[CatalogPaths.INDEX].orEmpty()).jsonObject
            index.getValue("retired").toString() shouldBe """["alpha","zeta"]"""
            plan.export.paths.first() shouldBe CatalogPaths.defaultsOf(GATEWAY_ID, 1)
            plan.export[CatalogPaths.INDEX].orEmpty() shouldContain """"owner": "com.example.gateway""""
            plan.export[
                CatalogPaths.documentationOf(
                    GATEWAY_ID,
                    1,
                ),
            ].orEmpty() shouldContain "Owner: com\\.example\\.gateway"
        }
    }

    context("the defaults of the application") {
        test("are the defaults of the template, the schema and the documentation") {
            val defaults = Gateway(port = PORT)
            val plan = catalog(APPLICATION) { entry(GATEWAY, defaults = defaults) }.plan()
            plan.export[CatalogPaths.defaultsOf(GATEWAY_ID, 1)].orEmpty() shouldContain "port: $PORT"
            plan.export[CatalogPaths.schemaOf(GATEWAY_ID, 1)].orEmpty() shouldContain "\"default\": $PORT"
            val documentation = plan.export[CatalogPaths.documentationOf(GATEWAY_ID, 1)].orEmpty()
            documentation shouldContain "| port | integer | $PORT |"
        }
    }

    context("the secrets") {
        test("appear in no exported file") {
            checkAll(Arb.string(minSize = 1), Arb.list(Arb.string(), 0..MAX_SECRETS)) { value, more ->
                val secret = MARKER + value
                val defaults = Vault(
                    user = "app",
                    password = Secret(secret),
                    tokens = more.map { token -> Secret(MARKER + token) },
                    keys = more.associateWith { token -> Secret(MARKER + token) },
                )
                val plan = catalog(APPLICATION) { entry(VAULT, defaults = defaults) }.plan()
                plan.export.files.forEach { file -> file.text shouldNotContain MARKER }
            }
        }

        test("of the model appear in no exported file") {
            val plan = catalog(APPLICATION) { entry(VAULT) }.plan()
            plan.export.files.forEach { file -> file.text shouldNotContain "vault-default-password" }
            plan.export[CatalogPaths.documentationOf("vault", 1)].orEmpty() shouldContain """\*\*\*\* | secret |"""
        }
    }

    context("hostile text") {
        val plan = catalog(APPLICATION) { entry(HOSTILE, location = "a|b <i>") }.plan()

        test("is escaped in the schema and reads back unchanged") {
            val schema = plan.export[HOSTILE_SCHEMA].orEmpty()
            isSafeToShow(schema.replace(oldValue = "\n", newValue = "")) shouldBe true
            val root = Json.parseToJsonElement(schema).jsonObject
            val definitions = root.getValue($$"$defs").jsonObject
            val hostile = definitions.getValue("Hostile").jsonObject
            val properties = hostile.getValue("properties").jsonObject
            val note = properties.getValue("note").jsonObject
            note.getValue("default").jsonPrimitive.content shouldBe HOSTILE_DEFAULT
            note.getValue("description").jsonPrimitive.content shouldBe HOSTILE_COMMENT
        }

        test("is escaped in the documentation") {
            val documentation = plan.export[HOSTILE_DOCUMENTATION].orEmpty()
            val lines = documentation.lines()
            val row = lines.single { line -> line.startsWith("| note |") }
            row.split(" | ").size shouldBe COLUMNS
            val tags = documentation.indices.filter { index -> documentation[index] == '<' }
            tags.all { index -> documentation[index - 1] == '\\' } shouldBe true
            documentation shouldNotContain "‮"
            documentation shouldNotContain " "
            documentation shouldContain "\\<script\\>"
            documentation shouldContain """Location: a\|b \<i\>"""
            lines.none { line -> line.startsWith("# heading") } shouldBe true
            lines.forEach { line -> isSafeToShow(line) shouldBe true }
        }

        test("keeps every markdown row in its cells for any description") {
            checkAll(Arb.string()) { text ->
                val escaped = Markdown.escaped(text)
                escaped shouldNotContain "\n"
                escaped.replace(oldValue = ESCAPED_BAR, newValue = "") shouldNotContain "|"
                isSafeToShow(escaped) shouldBe true
            }
        }
    }
}) {
    private companion object {
        const val COLUMNS: Int = 5
        const val SCHEMA_HEAD: Int = 3
        const val PORT: Int = 9_999
    }
}
