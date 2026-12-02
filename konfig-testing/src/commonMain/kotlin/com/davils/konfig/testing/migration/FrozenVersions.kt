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

import com.davils.konfig.catalog.CatalogDecision
import com.davils.konfig.catalog.CatalogPrevious
import com.davils.konfig.catalog.ConfigCatalog
import com.davils.konfig.catalog.ExportPlan
import com.davils.konfig.catalog.catalog
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.testing.ContractViolation
import com.davils.konfig.testing.internal.Violations

private const val APPLICATION: String = "frozen-versions"

/**
 * Checks this catalog against the checked-in catalog [previous] with the plan of the catalog, without writing
 * anything.
 *
 * @param previous the checked-in `versions.lock` and the schemas of the highest frozen versions, such as
 * `previousCatalog` reads them from a directory or a test reads them from its resources.
 * @param isLockRequired whether a current version the lock does not hold yet fails the contract, so that a test
 * fails until the catalog was exported after a new version.
 * @return the report.
 * @since 1.0.0
 */
public fun ConfigCatalog.frozenVersions(previous: CatalogPrevious, isLockRequired: Boolean = false): FrozenReport =
    reportOf(plan(previous), isLockRequired) { true }

/**
 * Checks this definition alone against the checked-in catalog [previous]; the other configurations of the lock are
 * ignored, its problems are not.
 *
 * @param T the model of the definition.
 * @param previous the checked-in `versions.lock` and the schema of the highest frozen version of the definition.
 * @param isLockRequired whether a current version the lock does not hold yet fails the contract.
 * @return the report.
 * @since 1.0.0
 */
public fun <T> ConfigDefinition<T>.frozenVersions(
    previous: CatalogPrevious,
    isLockRequired: Boolean = false,
): FrozenReport {
    val definition = this
    val single = catalog(APPLICATION) { entry(definition) }
    return reportOf(single.plan(previous), isLockRequired) { decision -> decision.id == id }
}

/**
 * Checks that this catalog honours its frozen versions, and fails the test otherwise: a released version was edited,
 * a new version has no migration from the highest frozen one, a change is breaking or the lock is broken.
 *
 * @param previous the checked-in `versions.lock` and the schemas of the highest frozen versions.
 * @param isLockRequired whether a current version the lock does not hold yet fails the contract.
 * @return the report, which passed.
 * @throws ContractViolation listing every failure if the contract does not hold.
 * @since 1.0.0
 */
public fun ConfigCatalog.shouldHonourFrozenVersions(
    previous: CatalogPrevious,
    isLockRequired: Boolean = false,
): FrozenReport = passed(frozenVersions(previous, isLockRequired))

/**
 * Checks that this definition honours its frozen versions, and fails the test otherwise.
 *
 * @param T the model of the definition.
 * @param previous the checked-in `versions.lock` and the schema of the highest frozen version of the definition.
 * @param isLockRequired whether a current version the lock does not hold yet fails the contract.
 * @return the report, which passed.
 * @throws ContractViolation listing every failure if the contract does not hold.
 * @since 1.0.0
 */
public fun <T> ConfigDefinition<T>.shouldHonourFrozenVersions(
    previous: CatalogPrevious,
    isLockRequired: Boolean = false,
): FrozenReport = passed(frozenVersions(previous, isLockRequired))

private fun passed(report: FrozenReport): FrozenReport {
    if (!report.isPassed) throw ContractViolation(Violations.of(report))
    return report
}

private fun reportOf(
    plan: ExportPlan,
    isLockRequired: Boolean,
    isConcerned: (CatalogDecision) -> Boolean,
): FrozenReport {
    val decisions = plan.decisions.filter(isConcerned)
    val accepted = decisions.filterIsInstance<CatalogDecision.Accepted>()
    return FrozenReport(
        problems = plan.problems,
        refused = decisions.filterIsInstance<CatalogDecision.Refused>(),
        unfrozen = accepted.filter { decision -> decision.locked != decision.version },
        isLockRequired = isLockRequired,
    )
}
