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
import com.davils.konfig.core.change.ConfigChange
import com.davils.konfig.core.change.ConfigChangeCause
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.diagnostic.ConfigLocation
import com.davils.konfig.core.document.ConfigDocuments
import com.davils.konfig.core.document.ConfigInclude
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.Server
import com.davils.konfig.core.fixture.layerOf
import com.davils.konfig.core.migration.MigrationOutcome
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.core.plan.planner
import com.davils.konfig.core.policy.ConfigLimits
import com.davils.konfig.core.policy.ConfigPolicies
import com.davils.konfig.core.resolve.Resolution
import com.davils.konfig.core.resolve.resolver
import com.davils.konfig.core.secret.Secret
import com.davils.konfig.core.secret.SecretReference
import com.davils.konfig.core.secret.SecretResolution
import com.davils.kore.core.validation.violation.Severity
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

private const val HOST_A_TEXT: String = "host: a\n"

private const val NAME: String = "server.yaml"
private const val OTHER: String = "other"

class ValueTypesTest : FunSpec({
    context("every value type") {
        test("differs from a value of another type") {
            val diagnostic = ConfigDiagnostic(
                pointer = JsonPointer.ROOT,
                code = ConfigurationViolationCodes.INVALID,
                severity = Severity.Error,
                message = OTHER,
            )
            val values: List<Any> = listOf(
                ConfigOrigin.Document(NAME, ConfigScope.User),
                ConfigOrigin.Environment(NAME),
                ConfigLimits.Default,
                ConfigPolicies.Default,
                diagnostic,
                ConfigLocation(source = NAME, line = 1, column = 1),
                ConfigInclude(NAME, isOptional = false, at = JsonPointer.ROOT),
                SecretResolution.Resolved(Secret(OTHER)),
                SecretReference(scheme = "env", locator = OTHER),
                Secret(OTHER),
                ConfigChange(
                    pointer = JsonPointer.ROOT,
                    origin = ConfigOrigin.Default,
                    cause = ConfigChangeCause.Updated,
                    isRestartRequired = false,
                ),
                MigrationOutcome.Failed(diagnostic),
            )

            values.forEach { value ->
                value shouldNotBe OTHER
                value shouldBe value
                value.hashCode() shouldBe value.hashCode()
            }
        }

        test("equals another one with the same facts") {
            val content = layerOf(SERVER, HOST_A_TEXT).content
            val parsing = ConfigDocuments.parse(SERVER, ConfigOrigin.Document(NAME, ConfigScope.User), HOST_A_TEXT)
            val resolution = SERVER.resolver().resolve(listOf(layerOf(SERVER, HOST_A_TEXT)))
            val resolved = resolution
                .shouldBeInstanceOf<Resolution.Resolved<Server>>()
            val plan = SERVER.planner().update(resolved, ConfigScope.User, resolved.value.copy(host = "b"))
            val write = plan.writes.single()

            MigrationOutcome.Migrated(content) shouldBe MigrationOutcome.Migrated(content)
            MigrationOutcome.Migrated(content).hashCode() shouldBe MigrationOutcome.Migrated(content).hashCode()
            MigrationOutcome.Migrated(content) shouldNotBe OTHER
            parsing shouldBe parsing
            parsing.hashCode() shouldBe parsing.hashCode()
            parsing shouldNotBe OTHER
            parsing.toString() shouldContain "Parsed(ConfigDocument"
            write shouldBe write
            write.hashCode() shouldBe write.hashCode()
            write shouldNotBe OTHER
            write.toString() shouldBe "LayerWrite(0, Document(\"server.yaml\", scope=user))"
        }
    }
})
