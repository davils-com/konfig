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

package com.davils.konfig.testing.internal

import com.davils.kaml.core.limit.YamlLimits
import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.store.ConfigResult
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.testing.ContractViolation
import com.davils.konfig.testing.fixture.BlindStorage
import com.davils.konfig.testing.storage.StorageContract
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private const val KEY: String = "probe"
private const val WHAT: String = "The check"

class InternalsTest : FunSpec({
    coroutineTestScope = true

    context("the expectations of a contract") {
        test("throw a violation for what they do not expect") {
            shouldThrow<ContractViolation> { Expect.isTrue(condition = false, what = WHAT) }
            shouldThrow<ContractViolation> { Expect.locked(ResourceLocking.Failed(StorageFailure.Locked), WHAT) }
            shouldThrow<ContractViolation> { Expect.present(ResourceRead.Absent, WHAT) }
            shouldThrow<ContractViolation> { Expect.applied(ConfigResult.Unchanged, WHAT) }
            shouldThrow<ContractViolation> { Expect.failed(ConfigResult.Unchanged, WHAT) }
            val violation = shouldThrow<ContractViolation> { expect<String?>(WHAT, actual = null) toBe "text" }
            violation.message.orEmpty() shouldContain "but was nothing"
        }

        test("crash only with a crash") {
            shouldThrow<ContractViolation> { CrashScenario.crashed { } }
        }
    }

    context("the trees of a migration contract") {
        test("probe mappings only and only once") {
            Trees.probed(yamlScalar(KEY), KEY) shouldBe null
            val mapping = yamlMapping(emptyList())
            val probed = Trees.probed(mapping, KEY) ?: yamlScalar(KEY)
            Trees.isProbed(probed, KEY) shouldBe true
            Trees.probed(probed, KEY) shouldBe null
            Trees.isProbed(yamlScalar(KEY), KEY) shouldBe false
        }

        test("point at the first difference") {
            val first = yamlMapping(emptyList())
            val second = Trees.probed(first, KEY) ?: first
            Trees.differenceOf(Trees.Pair(expected = first, actual = first), YamlLimits.Untrusted) shouldBe null
            Trees.differenceOf(Trees.Pair(expected = first, actual = second), YamlLimits.Untrusted) shouldBe
                JsonPointer.of(KEY)
        }
    }

    context("a storage that reports no change") {
        test("breaks the checks of the watch") {
            val checks = StorageContract(fixture = { test -> test(BlindStorage()) }).checks()
            val watching = checks.filter { check -> check.group == "watching" }
            watching.size shouldBe 2
            watching.forEach { check -> shouldThrow<ContractViolation> { check.run() } }
        }
    }
})
