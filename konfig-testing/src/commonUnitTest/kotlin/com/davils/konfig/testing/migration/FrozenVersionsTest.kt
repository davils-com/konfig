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

package com.davils.konfig.testing.migration

import com.davils.konfig.catalog.CatalogPaths
import com.davils.konfig.catalog.CatalogPrevious
import com.davils.konfig.catalog.RefusalReason
import com.davils.konfig.catalog.catalog
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.testing.ContractViolation
import com.davils.konfig.testing.fixture.FROZEN_EDITED
import com.davils.konfig.testing.fixture.FROZEN_ID
import com.davils.konfig.testing.fixture.FROZEN_V1
import com.davils.konfig.testing.fixture.FROZEN_V2
import com.davils.konfig.testing.fixture.FROZEN_WITHOUT_MIGRATION
import com.davils.konfig.testing.fixture.PLAIN
import com.davils.konfig.testing.fixture.SECRET_DROPPED
import com.davils.konfig.testing.fixture.SECRET_V1
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private const val APPLICATION: String = "inventory"

private fun <T> previousOf(definition: ConfigDefinition<T>): CatalogPrevious {
    val export = catalog(APPLICATION) { entry(definition) }.plan().export
    val schema = CatalogPaths.schemaOf(definition.id, definition.version)
    return CatalogPrevious(lock = export[CatalogPaths.LOCK], schemas = mapOf(schema to export[schema].orEmpty()))
}

private fun reasonsOf(report: FrozenReport): List<RefusalReason> =
    report.refused.flatMap { decision -> decision.refusals.map { refusal -> refusal.reason } }

class FrozenVersionsTest : FunSpec({
    context("a definition that honours its frozen versions") {
        test("passes against the catalog it was exported to") {
            val report = FROZEN_V1.shouldHonourFrozenVersions(previousOf(FROZEN_V1), isLockRequired = true)
            report.isPassed shouldBe true
            report.lines().shouldBeEmpty()
            report.unfrozen.shouldBeEmpty()
            report.toString() shouldBe "FrozenReport(problems=0, refused=0, unfrozen=0, isPassed=true)"
        }

        test("passes with a new version and its migration, which is not frozen yet") {
            val report = FROZEN_V2.shouldHonourFrozenVersions(previousOf(FROZEN_V1))
            report.unfrozen.single().version shouldBe 2
            val required = FROZEN_V2.frozenVersions(previousOf(FROZEN_V1), isLockRequired = true)
            required.isPassed shouldBe false
            required.lines().single() shouldContain "is not frozen in versions.lock yet"
            required.isLockRequired shouldBe true
        }

        test("ignores the other configurations of the lock") {
            val previous = previousOf(PLAIN)
            FROZEN_V1.shouldHonourFrozenVersions(previous).isPassed shouldBe true
            val whole = catalog(APPLICATION) { entry(FROZEN_V1) }.frozenVersions(previous)
            reasonsOf(whole) shouldBe listOf(RefusalReason.EntryRemoved)
        }
    }

    context("a definition that breaks its frozen versions") {
        test("is reported for a changed schema of a released version") {
            val report = FROZEN_EDITED.frozenVersions(previousOf(FROZEN_V1))
            reasonsOf(report) shouldBe listOf(RefusalReason.FrozenVersionChanged)
            report.lines().single() shouldContain "\"$FROZEN_ID\" version 1 against frozen version 1"
        }

        test("is reported for a new version without a migration") {
            reasonsOf(FROZEN_WITHOUT_MIGRATION.frozenVersions(previousOf(FROZEN_V1))) shouldBe
                listOf(RefusalReason.MissingMigration)
        }

        test("is reported for a breaking change") {
            val report = SECRET_DROPPED.frozenVersions(previousOf(SECRET_V1))
            reasonsOf(report) shouldBe listOf(RefusalReason.BreakingChange)
            report.lines().single() shouldContain " at "
        }

        test("is reported for a broken lock") {
            val report = FROZEN_V1.frozenVersions(CatalogPrevious(lock = "garbage\n"))
            report.problems.size shouldBe 1
            report.lines().single() shouldContain "versions.lock line"
            val violation = shouldThrow<ContractViolation> {
                catalog(
                    APPLICATION,
                ) { entry(FROZEN_V1) }.shouldHonourFrozenVersions(CatalogPrevious(lock = "garbage\n"))
            }
            violation.message.orEmpty() shouldContain "breaks its frozen versions with 1 failures"
        }

        test("fails the test") {
            shouldThrow<ContractViolation> { FROZEN_EDITED.shouldHonourFrozenVersions(previousOf(FROZEN_V1)) }
            catalog(
                APPLICATION,
            ) { entry(FROZEN_V1) }.shouldHonourFrozenVersions(previousOf(FROZEN_V1)).isPassed shouldBe true
        }
    }

    context("a report") {
        test("is a value") {
            val report = FROZEN_V1.frozenVersions(CatalogPrevious.NONE)
            report shouldBe FROZEN_V1.frozenVersions(CatalogPrevious.NONE)
            report.hashCode() shouldBe FROZEN_V1.frozenVersions(CatalogPrevious.NONE).hashCode()
            report.equals(report.unfrozen) shouldBe false
            report.unfrozen.single().locked shouldBe null
        }
    }
})
