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

import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.testing.ContractViolation
import com.davils.konfig.testing.internal.Violations

/**
 * Builds the migration contract of this definition with the samples and options of [block].
 *
 * ```
 * val contract = server.migrationContract {
 *     text(version = 1, name = "minimal", yaml = "address: localhost\n")
 *     value(version = 1, name = "full", value = ServerV1(address = "example.com", port = 80))
 *     current(name = "current", value = Server(host = "example.com"))
 * }
 * val report = contract.verify()
 * ```
 *
 * @param T the model of the definition.
 * @param block declares the samples and the options.
 * @return the contract.
 * @throws com.davils.kore.core.validation.report.ValidationException if a sample or an option is invalid; see
 * [MigrationContractBuilder].
 * @since 1.0.0
 */
public fun <T> ConfigDefinition<T>.migrationContract(
    block: MigrationContractBuilder<T>.() -> Unit,
): MigrationContract<T> {
    val builder = MigrationContractBuilder(this)
    builder.block()
    return builder.build()
}

/**
 * Checks that this definition honours its migration contract with the samples and options of [block], and fails
 * the test otherwise; every definition with migrations has a test that calls it.
 *
 * ```
 * test("the server honours its migration contract") {
 *     server.shouldHonourMigrationContract {
 *         text(version = 1, name = "released-1.0", yaml = "address: localhost\n")
 *         text(version = 2, name = "released-2.0", yaml = "\$version: 2\nhost: localhost\n")
 *     }
 * }
 * ```
 *
 * @param T the model of the definition.
 * @param block declares the samples and the options.
 * @return the report, which has no failure.
 * @throws ContractViolation listing every failure if a check fails.
 * @throws com.davils.kore.core.validation.report.ValidationException if a sample or an option is invalid.
 * @since 1.0.0
 */
public suspend fun <T> ConfigDefinition<T>.shouldHonourMigrationContract(
    block: MigrationContractBuilder<T>.() -> Unit,
): MigrationReport {
    val report = migrationContract(block).verify()
    if (!report.isPassed) throw ContractViolation(Violations.of(report))
    return report
}
