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

package com.davils.konfig.core

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.fixture.Collide
import com.davils.konfig.core.fixture.Drawing
import com.davils.konfig.core.fixture.Forest
import com.davils.konfig.core.fixture.Group
import com.davils.konfig.core.fixture.Required
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.Server
import com.davils.konfig.core.fixture.Shaped
import com.davils.konfig.core.fixture.Tree
import com.davils.konfig.core.fixture.Vault
import com.davils.konfig.core.policy.ConfigLimits
import com.davils.konfig.core.policy.ConfigPolicies
import com.davils.konfig.core.policy.OnInvalid
import com.davils.konfig.core.policy.OnPlaintextSecret
import com.davils.konfig.core.policy.OnUnknown
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.core.validation.violation.Severity
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

private const val ID: String = "server"
private const val LIMITS: Int = 7

private val INVALID_VERSION: String = ConfigurationViolationCodes.INVALID_VERSION.value
private val INVALID_MIGRATION: String = ConfigurationViolationCodes.INVALID_MIGRATION.value
private val INVALID_LIMIT: String = ConfigurationViolationCodes.INVALID_LIMIT.value

private fun codesOf(block: ConfigDefinitionBuilder<Server>.() -> Unit): List<String> {
    val failure = shouldThrow<ValidationException> { configuration(ID, block) }
    return failure.report.errors.map { violation -> violation.code.value }
}

private fun chained(steps: Int): ConfigDefinitionBuilder<Server>.() -> Unit = {
    version = steps + 1
    repeat(steps) { index -> migration(from = index + 1) { up { } } }
}

class ConfigDefinitionTest : FunSpec({
    context("secrets of a model") {
        test("finds a secret at any depth, in lists, maps and subclasses of a sealed class") {
            SERVER.containsSecrets() shouldBe true
            configuration<Vault>("vault").containsSecrets() shouldBe true
            configuration<Drawing>("drawing").containsSecrets() shouldBe true
        }

        test("counts a type it cannot look into as holding secrets") {
            configuration<Forest>("forest").containsSecrets() shouldBe true
        }

        test("finds none in a model without secrets, even a recursive one") {
            configuration<Tree>("tree").containsSecrets() shouldBe false
            configuration<Required>("required").containsSecrets() shouldBe false
            configuration<Shaped>("shaped").containsSecrets() shouldBe false
            configuration<Group>("group").containsSecrets() shouldBe false
        }
    }

    context("a valid definition") {
        test("keeps its id, version, policies, limits and migrations") {
            val definition = configuration<Server>(ID) {
                version = 2
                unversioned = 1
                migration(from = 1) {
                    up { }
                    down { }
                }
                policies {
                    onUnknown = OnUnknown.Fail
                    onPlaintextSecret = OnPlaintextSecret.Refuse
                    onInvalid = OnInvalid.Repair
                }
                limits { maxFiles = 2 }
            }

            definition.id shouldBe ID
            definition.version shouldBe 2
            definition.unversioned shouldBe 1
            definition.migrations.oldest shouldBe 1
            definition.policies.onUnknown shouldBe OnUnknown.Fail
            definition.policies shouldNotBe ConfigPolicies.Default
            definition.limits.maxFiles shouldBe 2
            definition.limits shouldNotBe ConfigLimits.Default
            definition.toString() shouldBe "ConfigDefinition(id=server, version=2)"
            definition.policies.toString() shouldContain "onUnknown=Fail"
            definition.limits.toString() shouldContain "files=2"
            definition.limits.hashCode() shouldBe definition.limits.hashCode()
            ConfigPolicies.Default.hashCode() shouldBe ConfigPolicies.Default.hashCode()
        }

        test("lists the properties without a default and the colliding environment variables") {
            configuration<Required>("required").required shouldContainExactly listOf(
                JsonPointer.of("name"),
                JsonPointer.of("size"),
                JsonPointer.of("kind"),
            )
            SERVER.required.shouldBeEmpty()
            SERVER.environmentCollisions.shouldBeEmpty()
        }

        test("warns about colliding environment variables without failing") {
            val builder = ConfigDefinitionBuilder("collide", Collide.serializer())

            val report = builder.validate()

            report.isValid shouldBe true
            report.warnings.map { violation -> violation.code } shouldContainExactly
                List(2) { ConfigurationViolationCodes.ENVIRONMENT_COLLISION }
            report.warnings.first().severity shouldBe Severity.Warning
        }
    }

    context("an invalid definition") {
        test("is refused for an id that is no kebab name") {
            listOf("", "Server", "my_server", "a".repeat(ConfigurationLimits.MAX_ID_LENGTH + 1)).forEach { id ->
                val failure = shouldThrow<ValidationException> { configuration<Server>(id) }
                failure.report.errors
                    .single()
                    .code shouldBe ConfigurationViolationCodes.INVALID_ID
            }
            configuration<Server>("a".repeat(ConfigurationLimits.MAX_ID_LENGTH)).id.length shouldBe
                ConfigurationLimits.MAX_ID_LENGTH
        }

        test("is refused for a model that is no class") {
            val failure = shouldThrow<ValidationException> { configuration(ID, ListSerializer(Int.serializer())) }

            failure.report.errors
                .single()
                .code shouldBe ConfigurationViolationCodes.INVALID_ROOT
        }

        test("is refused for a version out of range") {
            codesOf { version = 0 } shouldContainExactly listOf(INVALID_VERSION)
            codesOf { version = ConfigurationLimits.MAX_VERSION + 1 } shouldContainExactly listOf(INVALID_VERSION)
            codesOf { unversioned = 2 } shouldContainExactly listOf(INVALID_VERSION)
        }

        test("is refused for a chain of migrations with a gap, a repetition or a step too many") {
            val gap: ConfigDefinitionBuilder<Server>.() -> Unit = {
                version = 3
                migration(from = 1) { up { } }
            }
            val repeated: ConfigDefinitionBuilder<Server>.() -> Unit = {
                version = 2
                migration(from = 1) { up { } }
                migration(from = 1) { up { } }
            }

            codesOf(gap) shouldContainExactly listOf(INVALID_MIGRATION)
            codesOf(repeated) shouldContainExactly listOf(INVALID_MIGRATION)
            codesOf(chained(ConfigurationLimits.MAX_MIGRATION_STEPS + 1)) shouldContainExactly listOf(INVALID_MIGRATION)
            configuration(ID, chained(ConfigurationLimits.MAX_MIGRATION_STEPS)).migrations.migrations.size shouldBe
                ConfigurationLimits.MAX_MIGRATION_STEPS
        }

        test("is refused for a migration without exactly one up step, with two down steps or from version 0") {
            codesOf {
                version = 2
                migration(from = 1) { }
            } shouldContainExactly listOf(INVALID_MIGRATION)
            codesOf {
                version = 2
                migration(from = 1) {
                    up { }
                    up { }
                    down { }
                    down { }
                }
            } shouldContainExactly listOf(INVALID_MIGRATION, INVALID_MIGRATION)
            codesOf {
                version = 1
                migration(from = 0) { up { } }
            } shouldContainExactly listOf(INVALID_MIGRATION)
        }

        test("is refused for a limit below 1 or above its ceiling, and takes every ceiling") {
            codesOf { limits { maxTextLength = 0 } } shouldContainExactly listOf(INVALID_LIMIT)
            codesOf {
                limits {
                    maxTextLength = ConfigurationLimits.HARD_TEXT_LENGTH + 1
                    maxDepth = ConfigurationLimits.HARD_DEPTH + 1
                    maxNodes = ConfigurationLimits.HARD_NODES + 1
                    maxIncludes = ConfigurationLimits.HARD_INCLUDES + 1
                    maxIncludeDepth = ConfigurationLimits.HARD_INCLUDE_DEPTH + 1
                    maxFiles = ConfigurationLimits.HARD_FILES + 1
                    maxEnvironmentOverrides = ConfigurationLimits.HARD_ENVIRONMENT_OVERRIDES + 1
                }
            } shouldContainExactly List(LIMITS) { INVALID_LIMIT }
            val hardest = configuration<Server>(ID) {
                limits {
                    maxTextLength = ConfigurationLimits.HARD_TEXT_LENGTH
                    maxDepth = ConfigurationLimits.HARD_DEPTH
                    maxNodes = ConfigurationLimits.HARD_NODES
                    maxIncludes = ConfigurationLimits.HARD_INCLUDES
                    maxIncludeDepth = ConfigurationLimits.HARD_INCLUDE_DEPTH
                    maxFiles = ConfigurationLimits.HARD_FILES
                    maxEnvironmentOverrides = ConfigurationLimits.HARD_ENVIRONMENT_OVERRIDES
                }
            }
            hardest.limits.yaml.maximumInputLength shouldBe ConfigurationLimits.HARD_TEXT_LENGTH
        }
    }

    context("edges") {
        test(
            "refuses an unversioned version below the oldest, a migration from the highest version and a second block",
        ) {
            codesOf {
                version = 2
                unversioned = 0
                migration(from = 1) { up { } }
            } shouldContainExactly listOf(INVALID_VERSION)
            codesOf {
                version = ConfigurationLimits.MAX_VERSION
                migration(from = ConfigurationLimits.MAX_VERSION) { up { } }
            } shouldContainExactly listOf(INVALID_MIGRATION)
            codesOf {
                policies { }
                policies { }
                limits { }
                limits { }
            } shouldContainExactly listOf("kore.validation.duplicate", "kore.validation.duplicate")
        }
    }
})
