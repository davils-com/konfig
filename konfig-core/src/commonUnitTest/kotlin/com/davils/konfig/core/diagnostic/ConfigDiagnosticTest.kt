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

package com.davils.konfig.core.diagnostic

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.origin.ConfigScope
import com.davils.kore.core.validation.violation.Severity
import com.davils.kore.testing.HostileFragments
import com.davils.kore.testing.isSafeToShow
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

private const val SOURCE: String = "server.yaml"

class ConfigDiagnosticTest : FunSpec({
    context("a diagnostic") {
        test("shows its pointer, location, code and message") {
            val diagnostic = ConfigDiagnostic(
                pointer = JsonPointer.of("port"),
                code = ConfigurationViolationCodes.TYPE,
                severity = Severity.Error,
                message = "is wrong",
                location = ConfigLocation(source = SOURCE, line = 1, column = 2),
            )

            diagnostic.toString() shouldBe "Error at '/port' (server.yaml:1:2) [konfig.type]: is wrong"
            diagnostic.isError shouldBe true
            diagnostic shouldBe ConfigDiagnostic(
                pointer = JsonPointer.of("port"),
                code = ConfigurationViolationCodes.TYPE,
                severity = Severity.Error,
                message = "is wrong",
                location = ConfigLocation(source = SOURCE, line = 1, column = 2),
            )
            diagnostic.hashCode() shouldBe diagnostic.hashCode()
        }

        test("escapes every hostile message, source and name") {
            HostileFragments.all.forEach { fragment ->
                val diagnostic = ConfigDiagnostic(
                    pointer = JsonPointer.of(fragment),
                    code = ConfigurationViolationCodes.INVALID,
                    severity = Severity.Warning,
                    message = fragment,
                    location = ConfigLocation(source = fragment, line = 1, column = 1),
                )
                val origin = ConfigOrigin.Document(name = fragment, scope = ConfigScope.User, profile = fragment)

                isSafeToShow(diagnostic.toString()) shouldBe true
                isSafeToShow(origin.toString()) shouldBe true
                isSafeToShow(ConfigOrigin.Environment(fragment).toString()) shouldBe true
                diagnostic.isError shouldBe false
            }
        }
    }

    context("origins and scopes") {
        test("compare by their facts") {
            ConfigOrigin.Document(SOURCE, ConfigScope.User) shouldBe ConfigOrigin.Document(SOURCE, ConfigScope.User)
            ConfigOrigin.Document(
                SOURCE,
                ConfigScope.User,
            ) shouldNotBe ConfigOrigin.Document(SOURCE, ConfigScope.System)
            ConfigOrigin.Document(SOURCE, ConfigScope.User).hashCode() shouldBe
                ConfigOrigin.Document(SOURCE, ConfigScope.User).hashCode()
            ConfigOrigin.Environment("A").hashCode() shouldBe ConfigOrigin.Environment("A").hashCode()
            ConfigOrigin.Default.toString() shouldBe "Default"
            ConfigOrigin.Override.toString() shouldBe "Override"
            val profiled = ConfigOrigin.Document(name = SOURCE, scope = ConfigScope.Workspace, profile = "dev")
            profiled.toString() shouldBe """Document("server.yaml", scope=workspace, profile="dev")"""
            ConfigLocation(
                source = SOURCE,
                line = 1,
                column = 1,
            ).hashCode() shouldBe ConfigLocation(source = SOURCE, line = 1, column = 1).hashCode()
        }

        test("a scope is a kebab name") {
            ConfigScope("team-a").name shouldBe "team-a"
            ConfigScope.System.toString() shouldBe "system"
            shouldThrow<IllegalArgumentException> { ConfigScope("Team") }
        }
    }
})
