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

import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.testing.TestingLimits
import com.davils.konfig.testing.TestingViolationCodes
import com.davils.konfig.testing.fixture.DeadStorage
import com.davils.kore.core.validation.report.ValidationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private const val SERVER: String = "server.yaml"
private const val TEXT: String = "port: 1\n"
private const val LARGE: String = "port: 12345\n"

private val CONFIG: Resource = Resource(ResourceArea.Config, SERVER)
private val JOURNAL: Resource = Resource(ResourceArea.State, "server/journal")

private fun codesOf(exception: ValidationException) = exception.report.violations.map { violation -> violation.code }

class StorageSeedTest : FunSpec({
    coroutineTestScope = true

    context("a seed") {
        test("plants its texts in a storage in memory") {
            val storage = seededMemoryStorage {
                config(name = SERVER, text = TEXT)
                state(name = "server/journal", text = LARGE)
            }
            storage.textOf(CONFIG) shouldBe TEXT
            storage.textOf(JOURNAL) shouldBe LARGE
            storage.textOf(Resource(ResourceArea.Config, "missing.yaml")) shouldBe null
        }

        test("holds its resources and texts and shows no text") {
            val seed = storageSeed { config(name = SERVER, text = TEXT) }
            seed.resources shouldBe listOf(CONFIG)
            seed.textOf(CONFIG) shouldBe TEXT
            seed.textOf(JOURNAL) shouldBe null
            seed shouldBe storageSeed { config(name = SERVER, text = TEXT) }
            seed.hashCode() shouldBe storageSeed { config(name = SERVER, text = TEXT) }.hashCode()
            seed.equals(TEXT) shouldBe false
            seed.toString() shouldBe "StorageSeed(1 resources)"
        }

        test("refuses invalid and repeated names") {
            val refusal = shouldThrow<ValidationException> {
                storageSeed {
                    config(name = "../outside.yaml", text = TEXT)
                    config(name = SERVER, text = TEXT)
                    config(name = SERVER, text = LARGE)
                }
            }
            codesOf(refusal) shouldBe listOf(TestingViolationCodes.INVALID_SEED, TestingViolationCodes.INVALID_SEED)
        }

        test("keeps as many resources as allowed and reports one more") {
            storageSeed {
                repeat(TestingLimits.MAX_SEEDED_RESOURCES) { index -> config(name = "r$index.yaml", text = TEXT) }
            }.resources.size shouldBe TestingLimits.MAX_SEEDED_RESOURCES
            val refusal = shouldThrow<ValidationException> {
                storageSeed {
                    repeat(
                        TestingLimits.MAX_SEEDED_RESOURCES + 1,
                    ) { index -> config(name = "r$index.yaml", text = TEXT) }
                }
            }
            codesOf(refusal) shouldBe listOf(TestingViolationCodes.TOO_MANY)
        }

        test("fails when the storage refuses a text") {
            shouldThrow<IllegalStateException> {
                DeadStorage().seed(
                    storageSeed { config(name = SERVER, text = TEXT) },
                )
            }.message
                .orEmpty() shouldContain "refused the seed"
        }
    }

    context("reading a text") {
        test("fails on a text too large and on a failing storage") {
            val storage = seededMemoryStorage { config(name = SERVER, text = LARGE) }
            shouldThrow<IllegalStateException> { storage.textOf(CONFIG, maxSize = 1L) }
            shouldThrow<IllegalStateException> { DeadStorage().textOf(CONFIG) }
        }
    }
})
