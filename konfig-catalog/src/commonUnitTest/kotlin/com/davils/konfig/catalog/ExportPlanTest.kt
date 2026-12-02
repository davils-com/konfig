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
import com.davils.konfig.catalog.fixture.GATEWAY_DEFAULT
import com.davils.konfig.catalog.fixture.GATEWAY_DESCRIBED
import com.davils.konfig.catalog.fixture.GATEWAY_ID
import com.davils.konfig.catalog.fixture.GATEWAY_LOWERED
import com.davils.konfig.catalog.fixture.GATEWAY_NARROW
import com.davils.konfig.catalog.fixture.GATEWAY_PLAIN
import com.davils.konfig.catalog.fixture.GATEWAY_RAISED
import com.davils.konfig.catalog.fixture.GATEWAY_SAME_VERSION
import com.davils.konfig.catalog.fixture.GATEWAY_UNMIGRATED
import com.davils.konfig.catalog.fixture.GATEWAY_WIDE
import com.davils.konfig.catalog.fixture.Gateway
import com.davils.konfig.catalog.fixture.GatewayRaised
import com.davils.konfig.catalog.fixture.RecordingTarget
import com.davils.konfig.catalog.fixture.VAULT
import com.davils.konfig.catalog.fixture.lockOf
import com.davils.konfig.catalog.fixture.normalizedHashOf
import com.davils.konfig.catalog.fixture.previousOf
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.compatibility.SchemaChangeKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

private const val VAULT_ID: String = "vault"
private const val MAXIMUM: String = "2147483647"
private const val SCHEMA_ONE: String = "gateway/v1/gateway.schema.json"

private val first: ExportPlan = catalog(APPLICATION) { entry(GATEWAY) }.plan()

private fun planOf(definition: ConfigDefinition<*>, previous: CatalogPrevious = previousOf(first)): ExportPlan =
    catalog(APPLICATION) { entry(definition) }.plan(previous)

private fun refusedOf(plan: ExportPlan): CatalogDecision.Refused {
    plan.isAccepted shouldBe false
    return plan.decisions.single().shouldBeInstanceOf<CatalogDecision.Refused>()
}

private fun withSchema(text: String): CatalogPrevious =
    CatalogPrevious(lock = lockOf("$GATEWAY_ID 1 ${normalizedHashOf(text)}"), schemas = mapOf(SCHEMA_ONE to text))

class ExportPlanTest : FunSpec({
    context("an accepted plan") {
        test("takes a configuration exported the first time") {
            first.isAccepted shouldBe true
            first.problems.shouldBeEmpty()
            first.refused.shouldBeEmpty()
            first.application shouldBe APPLICATION
            val decision = first.decisions.single().shouldBeInstanceOf<CatalogDecision.Accepted>()
            decision.id shouldBe GATEWAY_ID
            decision.version shouldBe 1
            decision.locked shouldBe null
            decision.changes.shouldBeEmpty()
            decision.toString() shouldBe "Accepted(gateway, version=1, locked=none)"
            first.toString() shouldBe "ExportPlan(inventory, isAccepted=true, decisions=1, problems=0)"
        }

        test("takes an unchanged version") {
            val plan = planOf(GATEWAY)
            plan.isAccepted shouldBe true
            plan.decisions.single() shouldNotBe plan.export
            plan.decisions.single() shouldBe CatalogDecision.Accepted(
                id = GATEWAY_ID,
                version = 1,
                locked = 1,
                changes = emptyList(),
            )
            plan.export[CatalogPaths.LOCK] shouldBe first.export[CatalogPaths.LOCK]
            plan.decisions.single().toString() shouldBe "Accepted(gateway, version=1, locked=1)"
            val again = planOf(GATEWAY).decisions.single()
            plan.decisions.single().hashCode() shouldBe again.hashCode()
        }

        test("takes a released version whose description changed and rewrites its files") {
            val plan = planOf(GATEWAY_DESCRIBED)
            plan.isAccepted shouldBe true
            plan.decisions
                .single()
                .shouldBeInstanceOf<CatalogDecision.Accepted>()
                .locked shouldBe 1
            plan.export[SCHEMA_ONE].orEmpty() shouldContain "The host name the gateway answers to"
            plan.export[CatalogPaths.LOCK] shouldBe first.export[CatalogPaths.LOCK]
        }

        test("takes a raised version with a migration and lists its compatible changes") {
            val plan = planOf(GATEWAY_RAISED)
            plan.isAccepted shouldBe true
            val decision = plan.decisions.single().shouldBeInstanceOf<CatalogDecision.Accepted>()
            decision.locked shouldBe 1
            decision.version shouldBe 2
            decision.changes.map { change -> change.kind } shouldContain SchemaChangeKind.PropertyAdded
            val lock = plan.export[CatalogPaths.LOCK].orEmpty()
            val firstLock = first.export[CatalogPaths.LOCK].orEmpty()
            lock shouldContain firstLock.lines().single { line -> line.startsWith("$GATEWAY_ID 1 ") }
            lock shouldContain "$GATEWAY_ID 2 "
        }

        test("takes a raised version without a previous schema") {
            val previous = CatalogPrevious(lock = first.export[CatalogPaths.LOCK])
            planOf(GATEWAY_RAISED, previous).isAccepted shouldBe true
        }

        test("keeps the versions of a retired configuration") {
            val plan = catalog(APPLICATION) {
                entry(VAULT)
                retire(GATEWAY_ID)
            }.plan(previousOf(first))
            plan.isAccepted shouldBe true
            plan.decisions.map(CatalogDecision::id) shouldContainExactly listOf(VAULT_ID)
            plan.export[CatalogPaths.LOCK].orEmpty() shouldContain "$GATEWAY_ID 1 "
        }
    }

    context("a refused plan") {
        test("refuses a lowered version") {
            val raised = planOf(GATEWAY_RAISED)
            val decision = refusedOf(planOf(GATEWAY_LOWERED, previousOf(raised)))
            decision.reasons shouldContainExactly listOf(RefusalReason.VersionLowered)
            decision.refusals.single().locked shouldBe 2
            decision.locked shouldBe 2
            decision.version shouldBe 1
        }

        test("refuses a released version whose schema was edited") {
            val decision = refusedOf(planOf(GATEWAY_SAME_VERSION))
            decision.reasons shouldContainExactly listOf(RefusalReason.FrozenVersionChanged)
            decision.refusals.single().locked shouldBe 1
            decision.toString() shouldBe "Refused(gateway, version=1, locked=1, [FrozenVersionChanged])"
            decision shouldBe refusedOf(planOf(GATEWAY_SAME_VERSION))
            decision.hashCode() shouldBe refusedOf(planOf(GATEWAY_SAME_VERSION)).hashCode()
            decision shouldNotBe decision.refusals.single()
            decision.refusals.single() shouldNotBe decision
        }

        test("refuses a released version whose default changed") {
            val decision = refusedOf(planOf(GATEWAY_DEFAULT))
            decision.reasons shouldContainExactly listOf(RefusalReason.FrozenVersionChanged)
        }

        test("refuses a released version whose constraint changed") {
            val decision = refusedOf(planOf(GATEWAY_WIDE))
            decision.reasons shouldContainExactly listOf(RefusalReason.FrozenVersionChanged)
        }

        test("refuses defaults that cannot be written as a template") {
            val unwritable = Gateway(host = "\uD800")
            val plan = catalog(APPLICATION) { entry(GATEWAY, defaults = unwritable) }.plan()
            val decision = refusedOf(plan)
            decision.reasons shouldContainExactly listOf(RefusalReason.DefaultsUnwritable)
            decision.locked shouldBe null
            decision.refusals.single().locked shouldBe 1
            decision.toString() shouldBe "Refused(gateway, version=1, locked=none, [DefaultsUnwritable])"
            val raised = catalog(APPLICATION) { entry(GATEWAY_UNMIGRATED, defaults = GatewayRaised(host = "\uD800")) }
            refusedOf(raised.plan(previousOf(first))).reasons shouldContainExactly
                listOf(RefusalReason.DefaultsUnwritable, RefusalReason.MissingMigration)
        }

        test("refuses a raised version without a migration") {
            val decision = refusedOf(planOf(GATEWAY_UNMIGRATED))
            decision.reasons shouldContainExactly listOf(RefusalReason.MissingMigration)
        }

        test("refuses a breaking change such as a property that no longer holds secrets") {
            val decision = refusedOf(planOf(GATEWAY_PLAIN))
            decision.reasons shouldContainExactly listOf(RefusalReason.BreakingChange)
            val kinds = decision.refusals
                .single()
                .changes
                .map { change -> change.kind }
            kinds shouldContainExactly listOf(SchemaChangeKind.NoLongerSecret)
        }

        test("refuses a change that needs a migration without a raised version") {
            val decision = refusedOf(planOf(GATEWAY_NARROW))
            decision.reasons shouldContainExactly listOf(
                RefusalReason.FrozenVersionChanged,
                RefusalReason.RequiresMigration,
            )
            val kinds = decision.refusals[1].changes.map { change -> change.kind }
            kinds shouldContainExactly listOf(SchemaChangeKind.PropertyRemoved)
        }

        test("refuses a comparison cut short at its limits as breaking") {
            val properties = (0..CHANGES).joinToString(
                separator = ",",
            ) { index -> """"p$index": {"type": "string"}""" }
            val text = """{"type": "object", "properties": {$properties}}"""
            val decision = refusedOf(planOf(GATEWAY_RAISED, withSchema(text)))
            decision.reasons shouldContainExactly listOf(RefusalReason.BreakingChange)
        }

        test("refuses a configuration of the lock that has no entry") {
            val plan = catalog(APPLICATION) { entry(VAULT) }.plan(previousOf(first))
            plan.isAccepted shouldBe false
            val removed = plan.refused.single()
            removed.id shouldBe GATEWAY_ID
            removed.reasons shouldContainExactly listOf(RefusalReason.EntryRemoved)
            removed.version shouldBe 1
            plan.decisions.map(CatalogDecision::id) shouldContainExactly listOf(GATEWAY_ID, VAULT_ID)
        }

        test("refuses a previous schema that does not match the lock") {
            val previous = CatalogPrevious(
                lock = first.export[CatalogPaths.LOCK],
                schemas = mapOf(
                    SCHEMA_ONE to first.export[SCHEMA_ONE].orEmpty().replace(oldValue = MAXIMUM, newValue = "1"),
                ),
            )
            val decision = refusedOf(planOf(GATEWAY_RAISED, previous))
            decision.reasons shouldContainExactly listOf(RefusalReason.PreviousSchemaChanged)
        }

        test("reads a previous schema whose layout and descriptions changed") {
            val text = first.export[SCHEMA_ONE].orEmpty()
            val described = text.replace(oldValue = "The name the gateway answers to", newValue = "Edited")
            val edited = described.replace(oldValue = "\n", newValue = " ")
            val previous = CatalogPrevious(
                lock = first.export[CatalogPaths.LOCK],
                schemas = mapOf(SCHEMA_ONE to edited),
            )
            planOf(GATEWAY_RAISED, previous).isAccepted shouldBe true
        }

        test("refuses a previous schema that is no schema object") {
            listOf("42", "true", "{", "[1]").forEach { text ->
                val decision = refusedOf(planOf(GATEWAY_RAISED, withSchema(text)))
                decision.reasons shouldContainExactly listOf(RefusalReason.PreviousSchemaUnreadable)
            }
        }

        test("reads a previous schema at the limit and refuses one past it unread") {
            val longest = "{}" + " ".repeat(CatalogLimits.MAX_SCHEMA_SIZE - 2)
            val atLimit = CatalogPrevious(
                lock = first.export[CatalogPaths.LOCK],
                schemas = mapOf(SCHEMA_ONE to longest),
            )
            refusedOf(planOf(GATEWAY_RAISED, atLimit)).reasons shouldContainExactly
                listOf(RefusalReason.PreviousSchemaChanged)
            val past = withSchema("$longest ")
            refusedOf(planOf(GATEWAY_RAISED, past)).reasons shouldContainExactly
                listOf(RefusalReason.PreviousSchemaUnreadable)
        }

        test("refuses the whole plan when the lock cannot be read") {
            val plan = planOf(GATEWAY, CatalogPrevious(lock = "nonsense\n"))
            plan.isAccepted shouldBe false
            plan.decisions.shouldBeEmpty()
            plan.problems.map { problem -> problem.code } shouldContainExactly
                listOf(CatalogViolationCodes.LOCK_UNKNOWN_FORMAT)
            val problem = plan.problems.single()
            val again = planOf(GATEWAY, CatalogPrevious(lock = "nonsense\n")).problems.single()
            problem shouldBe again
            problem.hashCode() shouldBe again.hashCode()
            problem shouldNotBe problem.code
            plan.export[CatalogPaths.LOCK] shouldBe first.export[CatalogPaths.LOCK]
        }

        test("writes nothing") {
            val target = RecordingTarget()
            planOf(GATEWAY_UNMIGRATED).write(target) shouldBe CatalogWriting.Refused
            target.written.keys.shouldBeEmpty()
            CatalogWriting.Refused.toString() shouldBe "Refused"
        }
    }

    context("the reasons") {
        test("carry a stable code and a constant message") {
            RefusalReason.entries.forEach { reason ->
                reason.code.value shouldContain "konfig.catalog."
                reason.message.isNotBlank() shouldBe true
            }
            val refusal = CatalogRefusal(RefusalReason.EntryRemoved, 1)
            refusal shouldBe CatalogRefusal(RefusalReason.EntryRemoved, 1)
            refusal.hashCode() shouldBe CatalogRefusal(RefusalReason.EntryRemoved, 1).hashCode()
            refusal.toString() shouldBe "CatalogRefusal(EntryRemoved, locked=1, changes=0)"
            refusal shouldNotBe RefusalReason.EntryRemoved
        }
    }
}) {
    private companion object {
        const val CHANGES: Int = 1_100
    }
}
