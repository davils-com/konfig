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
import com.davils.konfig.catalog.fixture.VAULT
import com.davils.konfig.catalog.fixture.tinyOf
import com.davils.kore.core.validation.report.ValidationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain

private const val SECRET_OWNER: String = "Secret Owner"
private const val LEGACY: String = "legacy"

private fun codesOf(application: String = APPLICATION, block: CatalogBuilder.() -> Unit): List<String> {
    val refusal = shouldThrow<ValidationException> { catalog(application, block) }
    return refusal.report.violations.map { violation -> violation.code.value }
}

class CatalogTest : FunSpec({
    context("a declaration") {
        test("keeps its entries and retired ids in their order") {
            val catalog = catalog(APPLICATION) {
                entry(VAULT, location = "secrets/vault.yaml", owner = "com.example.vault")
                entry(GATEWAY)
                retire(LEGACY)
                retire(LEGACY)
            }
            catalog.application shouldBe APPLICATION
            catalog.entries.map(CatalogEntry<*>::id) shouldContainExactly listOf("vault", GATEWAY_ID)
            catalog.entries[1].location shouldBe "gateway.yaml"
            catalog.entries[1].owner shouldBe null
            catalog.entries[1].defaults shouldBe null
            catalog.entries[1].version shouldBe 1
            catalog.entries[0].definition shouldBe VAULT
            catalog.retired shouldContainExactly listOf(LEGACY)
            catalog.toString() shouldBe "ConfigCatalog(inventory, entries=2, retired=1)"
            catalog.entries[0].toString() shouldBe
                """CatalogEntry(vault, version=1, owner="com.example.vault", location="secrets/vault.yaml")"""
            catalog.entries[1].toString() shouldBe
                """CatalogEntry(gateway, version=1, owner=application, location="gateway.yaml")"""
        }

        test("refuses an application that is no lower-case kebab name") {
            codesOf("Inventory") {} shouldContainExactly listOf(CatalogViolationCodes.INVALID_APPLICATION.value)
            val longest = "a".repeat(CatalogLimits.MAX_APPLICATION_LENGTH)
            catalog(longest) {}.application shouldBe longest
            codesOf(longest + "a") {} shouldContainExactly listOf(CatalogViolationCodes.INVALID_APPLICATION.value)
        }

        test("refuses an owner that is no lower-case name and never shows it") {
            val refusal = shouldThrow<ValidationException> {
                catalog(
                    APPLICATION,
                ) { entry(GATEWAY, owner = SECRET_OWNER) }
            }
            refusal.report.violations.map { it.code } shouldContainExactly listOf(CatalogViolationCodes.INVALID_OWNER)
            refusal.message shouldNotContain SECRET_OWNER
            val longest = "o".repeat(CatalogLimits.MAX_OWNER_LENGTH)
            catalog(APPLICATION) { entry(GATEWAY, owner = longest) }.entries[0].owner shouldBe longest
            codesOf { entry(GATEWAY, owner = longest + "o") } shouldContainExactly
                listOf(CatalogViolationCodes.INVALID_OWNER.value)
        }

        test("refuses a location that is empty, too long or not printable") {
            val invalid = CatalogViolationCodes.INVALID_LOCATION.value
            codesOf { entry(GATEWAY, location = "") } shouldContainExactly listOf(invalid)
            codesOf { entry(GATEWAY, location = "a\nb") } shouldContainExactly listOf(invalid)
            codesOf { entry(GATEWAY, location = "a\u202Eb") } shouldContainExactly listOf(invalid)
            val longest = "l".repeat(CatalogLimits.MAX_LOCATION_LENGTH)
            catalog(APPLICATION) { entry(GATEWAY, location = longest) }.entries[0].location shouldBe longest
            codesOf { entry(GATEWAY, location = longest + "l") } shouldContainExactly listOf(invalid)
            val windows = """C:\Users\app\gateway.yaml"""
            catalog(APPLICATION) { entry(GATEWAY, location = windows) }.entries[0].location shouldBe windows
        }

        test("refuses two entries with one id") {
            codesOf {
                entry(GATEWAY)
                entry(GATEWAY)
            } shouldContainExactly listOf(CatalogViolationCodes.DUPLICATE_ENTRY.value)
        }

        test("refuses a retired id that is invalid or still has an entry") {
            codesOf { retire("Not An Id") } shouldContainExactly listOf(CatalogViolationCodes.INVALID_RETIRED.value)
            codesOf {
                entry(GATEWAY)
                retire(GATEWAY_ID)
            } shouldContainExactly listOf(CatalogViolationCodes.RETIRED_ENTRY.value)
        }

        test("takes at most the most entries and reports the rest once") {
            val definitions = (0..CatalogLimits.MAX_ENTRIES).map { index -> tinyOf("tiny-$index") }
            val full = catalog(APPLICATION) { definitions.dropLast(1).forEach { definition -> entry(definition) } }
            full.entries.size shouldBe CatalogLimits.MAX_ENTRIES
            codesOf { definitions.forEach { definition -> entry(definition) } } shouldContainExactly
                listOf(CatalogViolationCodes.TOO_MANY_ENTRIES.value)
        }

        test("takes at most the most retired ids and reports the rest once") {
            val ids = (0..CatalogLimits.MAX_RETIRED).map { index -> "retired-$index" }
            val full = catalog(APPLICATION) { ids.dropLast(1).forEach { id -> retire(id) } }
            full.retired.size shouldBe CatalogLimits.MAX_RETIRED
            codesOf { ids.forEach { id -> retire(id) } } shouldContainExactly
                listOf(CatalogViolationCodes.TOO_MANY_RETIRED.value)
        }
    }
})
