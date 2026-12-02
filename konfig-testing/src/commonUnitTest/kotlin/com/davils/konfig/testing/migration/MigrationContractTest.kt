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

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.testing.ContractViolation
import com.davils.konfig.testing.TestingLimits
import com.davils.konfig.testing.TestingViolationCodes
import com.davils.konfig.testing.fixture.BROKEN_DOWN
import com.davils.konfig.testing.fixture.CHATTY_VERSIONS
import com.davils.konfig.testing.fixture.FAILING
import com.davils.konfig.testing.fixture.FORGETFUL
import com.davils.konfig.testing.fixture.FROZEN_WITHOUT_MIGRATION
import com.davils.konfig.testing.fixture.LOSSY
import com.davils.konfig.testing.fixture.ONE_WAY
import com.davils.konfig.testing.fixture.PLAIN
import com.davils.konfig.testing.fixture.RENAMED
import com.davils.konfig.testing.fixture.Server
import com.davils.konfig.testing.fixture.ServerV1
import com.davils.konfig.testing.fixture.ServerV2
import com.davils.konfig.testing.fixture.TINY
import com.davils.konfig.testing.fixture.TINY_LENGTH
import com.davils.konfig.testing.fixture.TYPED
import com.davils.konfig.testing.fixture.Unencodable
import com.davils.konfig.testing.fixture.VAULT
import com.davils.konfig.testing.fixture.chatty
import com.davils.konfig.testing.fixture.flaky
import com.davils.konfig.testing.fixture.restless
import com.davils.konfig.testing.secret.fakeSecretResolver
import com.davils.kore.core.validation.report.ValidationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.time.Duration

private const val MINIMAL: String = "minimal"
private const val CURRENT: String = "current"
private const val SECOND: String = "second"
private const val V1_TEXT: String = "address: example.com\nport: 81\n"
private val V2_TEXT: String = listOf($$"$version: 2", "host: example.com", "port: 81", "").joinToString("\n")
private const val SECRET_VALUE: String = "very-secret-password"
private const val CHATTY_SAMPLES: Int = 30
private val INCLUDING: String = listOf($$"$include:", "  - other.yaml", "address: a", "").joinToString("\n")
private const val LONG: Int = 65
private const val FIVE: Int = 5
private const val THIRD: Int = 3

private suspend fun <T> ConfigDefinition<T>.verified(block: MigrationContractBuilder<T>.() -> Unit): MigrationReport =
    migrationContract(block).verify()

private fun MigrationReport.checks(): List<MigrationCheck> = failures.map(MigrationFailure::check)

private fun codesOf(exception: ValidationException) = exception.report.violations.map { violation -> violation.code }

class MigrationContractTest : FunSpec({
    coroutineTestScope = true

    context("a definition that honours its contract") {
        test("passes with texts and values of every version") {
            val report = RENAMED.shouldHonourMigrationContract {
                text(version = 1, name = MINIMAL, yaml = "address: example.com\n")
                text(version = 1, name = "empty", yaml = "")
                value(version = 1, name = "typed", value = ServerV1(address = "typed.example", port = 82))
                text(version = 2, name = CURRENT, yaml = V2_TEXT)
                current(name = "value", value = ServerV2(host = "value.example"))
            }
            report.isPassed shouldBe true
            report.samples shouldBe FIVE
            report.id shouldBe "server"
            report.version shouldBe 2
            report.toString() shouldBe "MigrationReport(server, version=2, samples=5, failures=0)"
        }

        test("passes through a typed migration and every version in between") {
            val report = TYPED.shouldHonourMigrationContract {
                text(version = 1, name = MINIMAL, yaml = V1_TEXT)
                value(version = 2, name = SECOND, value = ServerV2(host = "second.example"))
                current(name = CURRENT, value = Server(host = "third.example"))
            }
            report.isPassed shouldBe true
        }

        test("passes along an irreversible migration without a round trip") {
            val report = ONE_WAY.shouldHonourMigrationContract {
                text(version = 1, name = MINIMAL, yaml = V1_TEXT)
                text(version = 2, name = CURRENT, yaml = V2_TEXT)
            }
            report.isPassed shouldBe true
        }

        test("resolves the secrets of a sample with its resolvers") {
            val report = VAULT.shouldHonourMigrationContract {
                secrets(fakeSecretResolver("vault") { secret(locator = "db", value = SECRET_VALUE) })
                text(version = 1, name = "referenced", yaml = $$"password: ${vault:db}\n")
            }
            report.isPassed shouldBe true
            report.toString() shouldNotContain SECRET_VALUE
        }

        test("passes a definition without migrations and without samples when no sample is required") {
            val report = PLAIN.verified { isEveryVersionSampled = false }
            report.isPassed shouldBe true
        }
    }

    context("a definition that breaks its contract") {
        test("is reported for a round trip and an upgrade that lose values") {
            val report = LOSSY
                .verified {
                    text(version = 1, name = MINIMAL, yaml = V1_TEXT)
                    text(version = 2, name = CURRENT, yaml = V2_TEXT)
                }
            report.checks() shouldContainExactly listOf(
                MigrationCheck.RoundTrip,
                MigrationCheck.UnknownKeys,
                MigrationCheck.RoundTrip,
                MigrationCheck.UnknownKeys,
            )
            report.failures.first().pointer shouldBe JsonPointer.of("host")
            report.failures.first().version shouldBe 1
            report.failures[1].pointer shouldBe JsonPointer.of(MigrationContractBuilder.DEFAULT_UNKNOWN_KEY)
        }

        test("is reported for a way back that loses a value the older version cannot hold") {
            val report = TYPED
                .verified {
                    text(version = 1, name = MINIMAL, yaml = V1_TEXT)
                    text(version = 2, name = SECOND, yaml = V2_TEXT)
                    current(name = CURRENT, value = Server(host = "third.example", tags = listOf("a", "b")))
                }
            report.checks() shouldBe listOf(MigrationCheck.RoundTrip, MigrationCheck.RoundTrip)
            report.failures.map(MigrationFailure::version) shouldBe listOf(1, 2)
        }

        test("is reported for a way back that loses an unknown key") {
            val report = FORGETFUL.verified { text(version = 1, name = MINIMAL, yaml = V1_TEXT) }
            report.checks() shouldContain MigrationCheck.UnknownKeys
            report.checks() shouldContain MigrationCheck.Coverage
        }

        test("is reported for a migration that fails") {
            val report = FAILING
                .verified {
                    text(version = 1, name = MINIMAL, yaml = V1_TEXT)
                    text(version = 2, name = CURRENT, yaml = V2_TEXT)
                }
            report.checks() shouldBe listOf(MigrationCheck.Upgrade)
            report.failures.single().code shouldBe ConfigurationViolationCodes.MIGRATION_FAILED
            report.failures.single().sample shouldBe MINIMAL
        }

        test("is reported for a migration that is not deterministic") {
            val report = restless().verified { text(version = 1, name = MINIMAL, yaml = V1_TEXT) }
            report.checks() shouldContain MigrationCheck.Idempotence
            report.checks() shouldContain MigrationCheck.Composition
        }

        test("is reported for samples that cannot be read or decoded") {
            val report = RENAMED
                .verified {
                    text(version = 1, name = "broken", yaml = "address: [\n")
                    text(version = 1, name = "mismatched", yaml = V2_TEXT)
                    text(version = 1, name = "including", yaml = INCLUDING)
                    text(version = 1, name = "mistyped", yaml = "address: a\nport: not-a-number\n")
                    text(version = 2, name = CURRENT, yaml = V2_TEXT)
                }
            report.checks().toSet() shouldBe setOf(MigrationCheck.Parsing, MigrationCheck.Decoding)
            report.failures.map(MigrationFailure::sample).toSet() shouldBe
                setOf("broken", "mismatched", "including", "mistyped")
        }

        test("is reported for a version older than the oldest") {
            val report = FROZEN_WITHOUT_MIGRATION.verified {
                text(version = 1, name = MINIMAL, yaml = V1_TEXT)
                text(version = 2, name = CURRENT, yaml = V2_TEXT)
            }
            report.checks() shouldBe listOf(MigrationCheck.Coverage)
            report.failures.single().sample shouldBe MINIMAL
        }

        test("is reported for missing and unknown versions") {
            val report = RENAMED.verified { text(version = 3, name = "future", yaml = V2_TEXT) }
            report.checks() shouldBe listOf(MigrationCheck.Coverage, MigrationCheck.Coverage, MigrationCheck.Coverage)
            report.failures.map(MigrationFailure::version) shouldBe listOf(1, 2, THIRD)
            report.failures.first().sample shouldBe null
        }

        test("keeps as many failures as allowed and counts the others") {
            val report = chatty()
                .verified {
                    repeat(CHATTY_SAMPLES) { index -> text(version = 1, name = "sample-$index", yaml = "n: 0\n") }
                }
            report.failures.size shouldBe TestingLimits.MAX_FAILURES
            report.omitted shouldBeGreaterThan 0
            report.failures.first().version shouldBe 2
            CHATTY_VERSIONS shouldBeGreaterThan 2
            val violation = shouldThrow<ContractViolation> {
                chatty().shouldHonourMigrationContract { text(version = 1, name = MINIMAL, yaml = "n: 0\n") }
            }
            violation.message.orEmpty() shouldContain "breaks its migration contract"
            violation.message.orEmpty() shouldContain "... and"
        }
    }

    context("a definition with a broken way") {
        test("is reported for a migration that fails now and then") {
            val report = flaky().verified {
                text(version = 1, name = MINIMAL, yaml = V1_TEXT)
                text(version = 1, name = SECOND, yaml = V1_TEXT)
                text(version = 2, name = CURRENT, yaml = V2_TEXT)
            }
            report.checks() shouldContain MigrationCheck.Idempotence
            report.checks() shouldContain MigrationCheck.UnknownKeys
        }

        test("is reported for a way back that fails") {
            val report = BROKEN_DOWN.verified {
                text(version = 1, name = MINIMAL, yaml = V1_TEXT)
                text(version = 2, name = CURRENT, yaml = V2_TEXT)
            }
            report.checks().toSet() shouldBe setOf(MigrationCheck.RoundTrip, MigrationCheck.UnknownKeys)
        }

        test("is reported for an upgrade it cannot write and read back") {
            val report = TINY.verified {
                current(name = CURRENT, value = ServerV2(host = "h".repeat(TINY_LENGTH)))
            }
            report.checks() shouldBe listOf(MigrationCheck.Idempotence)
        }

        test("adds no unknown key a sample holds already") {
            val probed = "${MigrationContractBuilder.DEFAULT_UNKNOWN_KEY}: kept\n"
            RENAMED.shouldHonourMigrationContract {
                text(version = 1, name = MINIMAL, yaml = V1_TEXT + probed)
                text(version = 2, name = CURRENT, yaml = V2_TEXT + probed)
            }
        }
    }

    context("a failure") {
        test("is a value") {
            val failures = RENAMED.verified { isEveryVersionSampled = true }.failures
            val again = RENAMED.verified { }
            failures.first() shouldBe again.failures.first()
            failures.first().hashCode() shouldBe failures.first().hashCode()
            failures.first().equals(failures) shouldBe false
            failures.first().toString() shouldBe """[Coverage] version 1 at "": No sample covers version 1"""
            val failed = FAILING.verified { text(version = 1, name = MINIMAL, yaml = V1_TEXT) }
            failed.failures.last().toString() shouldContain """[Upgrade] sample "minimal" version 1 at "" (konfig."""
            failed shouldBe FAILING.verified { text(version = 1, name = MINIMAL, yaml = V1_TEXT) }
            failed.hashCode() shouldBe failed.hashCode()
            failed.equals(failures) shouldBe false
        }
    }

    context("the declarations of a contract") {
        test("hold the samples and the options") {
            val contract = RENAMED.migrationContract {
                text(version = 1, name = MINIMAL, yaml = V1_TEXT)
                current(name = CURRENT, value = ServerV2())
                unknownKey = "x-probe"
                isEveryVersionSampled = false
                defaults = ServerV2(port = 1)
            }
            contract.samples.map(MigrationSample::isTyped) shouldBe listOf(false, true)
            contract.samples.first().toString() shouldBe """MigrationSample("minimal", version=1)"""
            contract.unknownKey shouldBe "x-probe"
            contract.isEveryVersionSampled shouldBe false
            contract.definition shouldBe RENAMED
            contract.toString() shouldBe "MigrationContract(server, samples=2)"
        }

        test("refuse invalid and repeated samples and an invalid unknown key") {
            val refusal = shouldThrow<ValidationException> {
                RENAMED.migrationContract {
                    text(version = 1, name = MINIMAL, yaml = V1_TEXT)
                    text(version = 2, name = MINIMAL, yaml = V2_TEXT)
                    text(version = 0, name = "", yaml = V1_TEXT)
                    value(version = 1, name = "unencodable", value = "x", serializer = Unencodable)
                    unknownKey = $$"$probe"
                }
            }
            codesOf(refusal) shouldBe listOf(
                TestingViolationCodes.DUPLICATE_SAMPLE,
                TestingViolationCodes.INVALID_SAMPLE,
                TestingViolationCodes.INVALID_SAMPLE,
                TestingViolationCodes.INVALID_SAMPLE,
                TestingViolationCodes.INVALID_PROBE,
            )
            shouldThrow<ValidationException> { RENAMED.migrationContract { unknownKey = "" } }
            shouldThrow<ValidationException> { RENAMED.migrationContract { unknownKey = "k".repeat(LONG) } }
            shouldThrow<ValidationException> {
                RENAMED.migrationContract { text(version = 1, name = "n".repeat(LONG), yaml = V1_TEXT) }
            }
            shouldThrow<ValidationException> {
                RENAMED.migrationContract {
                    text(
                        version = ConfigurationLimits.MAX_VERSION + 1,
                        name = MINIMAL,
                        yaml = "",
                    )
                }
            }
            shouldThrow<ValidationException> {
                RENAMED.migrationContract {
                    text(
                        version = 1,
                        name = "a\u202Eb",
                        yaml = V1_TEXT,
                    )
                }
            }
            shouldThrow<ValidationException> { RENAMED.migrationContract { unknownKey = "x\u0000" } }
            shouldThrow<ValidationException> { RENAMED.migrationContract { secretTimeout = Duration.ZERO } }
        }

        test("keep as many samples as allowed and report one more") {
            val full = RENAMED.migrationContract {
                repeat(TestingLimits.MAX_SAMPLES) { index -> text(version = 1, name = "s$index", yaml = V1_TEXT) }
            }
            full.samples.size shouldBe TestingLimits.MAX_SAMPLES
            val refusal = shouldThrow<ValidationException> {
                RENAMED.migrationContract {
                    repeat(
                        TestingLimits.MAX_SAMPLES + 1,
                    ) { index -> text(version = 1, name = "s$index", yaml = V1_TEXT) }
                }
            }
            codesOf(refusal) shouldBe listOf(TestingViolationCodes.TOO_MANY)
        }
    }
})
