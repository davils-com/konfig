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

package com.davils.konfig.testing.storage

import com.davils.konfig.testing.ContractViolation
import com.davils.konfig.testing.fixture.DeadKeyValueStore
import com.davils.konfig.testing.fixture.DeadStorage
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private const val OPTIONAL_CHECKS: Int = 3

class StorageContractTest : FunSpec({
    coroutineTestScope = true

    context("the storage in memory") {
        val checks = StorageContract(MemoryStorageFixture).checks()
        checks.forEach { check -> test(check.toString()) { check.run() } }
    }

    context("the storage of files on a provider in memory") {
        val checks = StorageContract(FileStorageFixture).checks()
        checks.forEach { check -> test(check.toString()) { check.run() } }
    }

    context("the key-value storage on a key-value store in memory") {
        val fixture = KeyValueStorageFixture(MemoryKeyValueFixture) { prefix = "app:" }
        val checks = StorageContract(fixture).checks()
        checks.forEach { check -> test(check.toString()) { check.run() } }
    }

    context("the key-value store in memory") {
        val contract = KeyValueContract(MemoryKeyValueFixture, isListingLimitChecked = false)
        contract.checks().forEach { check -> test(check.toString()) { check.run() } }
    }

    context("a storage that fails everything") {
        test("breaks every check of the contract") {
            val checks = StorageContract(fixture = { test -> test(DeadStorage()) }).checks()
            checks.forEach { check ->
                val violation = shouldThrow<ContractViolation> { check.run() }
                violation.message.orEmpty() shouldContain "should"
            }
        }

        test("breaks every check of the key-value contract") {
            val checks = KeyValueContract(
                fixture = { test -> test(DeadKeyValueStore()) },
                isWatched = true,
            ).checks()
            checks.forEach { check -> shouldThrow<ContractViolation> { check.run() } }
        }
    }

    context("a contract") {
        test("holds only the checks it is asked for") {
            val full = StorageContract(MemoryStorageFixture).checks()
            val lean = StorageContract(MemoryStorageFixture, isWatched = false, isListingLimitChecked = false).checks()
            full.size - lean.size shouldBe OPTIONAL_CHECKS
            lean.map(StorageCheck::group).toSet() shouldBe setOf("reading", "writing", "listing", "locking", "journal")
            full.first() shouldBe lean.first()
            full.first().hashCode() shouldBe lean.first().hashCode()
            full.first().equals(full.first().name) shouldBe false
            full.first().toString() shouldBe "reading: reads nothing from a resource that was never written"
            StorageContract(MemoryStorageFixture).toString() shouldBe "StorageContract(MemoryStorageFixture)"
            KeyValueContract(MemoryKeyValueFixture).toString() shouldBe "KeyValueContract(MemoryKeyValueFixture)"
            KeyValueStorageFixture().toString() shouldBe "KeyValueStorageFixture(MemoryKeyValueFixture)"
            FileStorageFixture.toString() shouldBe "FileStorageFixture"
            FileStorageFixture.ROOT.toString() shouldContain "config"
        }
    }
})
