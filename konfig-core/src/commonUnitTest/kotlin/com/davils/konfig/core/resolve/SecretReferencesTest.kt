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

package com.davils.konfig.core.resolve

import com.davils.kaml.core.Yaml
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kaml.serialization.yamlFormat
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.configuration
import com.davils.konfig.core.fixture.FakeSecrets
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.Server
import com.davils.konfig.core.fixture.environmentOf
import com.davils.konfig.core.fixture.layerOf
import com.davils.konfig.core.fixture.linesOf
import com.davils.konfig.core.internal.NodePaths
import com.davils.konfig.core.layer.ConfigLayer
import com.davils.konfig.core.layer.ConfigLayers
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.policy.OnPlaintextSecret
import com.davils.konfig.core.secret.Secret
import com.davils.konfig.core.secret.environmentSecrets
import com.davils.kore.core.validation.violation.Severity
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val PASSWORD: String = "hunter2-secret"
private const val REFERENCE: String = $$"${env:DB_PASSWORD}"
private const val VAULT: String = "vault"
private const val LOCATOR: String = "db"

private val PASSWORD_POINTER: JsonPointer = JsonPointer.of("database", "password")
private val SECRETS = environmentSecrets(environmentOf(mapOf("DB_PASSWORD" to PASSWORD)))

private suspend fun resolve(text: String, extra: List<ConfigLayer> = emptyList()): Resolution<Server> =
    SERVER.resolver { secrets(SECRETS) }.resolve(listOf(layerOf(SERVER, text)) + extra)

private fun codesOf(resolution: Resolution<*>) = resolution.diagnostics.map { diagnostic -> diagnostic.code }

class SecretReferencesTest : FunSpec({
    coroutineTestScope = true

    context("a reference in a text") {
        test("is resolved into the value while the merged tree keeps the reference") {
            val resolution = resolve("database:\n  password: $REFERENCE\n")

            val resolved = resolution.shouldBeInstanceOf<Resolution.Resolved<Server>>()
            resolved.value.database.password
                .reveal() shouldBe PASSWORD
            resolved.node.toString() shouldNotContain PASSWORD
            NodePaths.textAt(resolved.origins.node, PASSWORD_POINTER) shouldBe REFERENCE
            resolved.value.toString() shouldNotContain PASSWORD
            resolved.diagnostics.shouldBeEmpty()
            resolved.plaintext.shouldBeEmpty()
        }

        test("is resolved in lists and maps of secrets") {
            val text = linesOf("tokens:", "  - $REFERENCE", "keys:", "  main: $REFERENCE")

            val value = resolve(text).shouldBeInstanceOf<Resolution.Resolved<Server>>().value

            value.tokens.single().reveal() shouldBe PASSWORD
            value.keys.getValue("main").reveal() shouldBe PASSWORD
        }

        test("records the lease the resolver hands out") {
            val vault = FakeSecrets(VAULT, mapOf(LOCATOR to PASSWORD), lease = 2.minutes)
            val resolver = SERVER.resolver { secrets(vault) }

            val resolution = resolver.resolve(listOf(layerOf(SERVER, $$"database:\n  password: ${vault:db}\n")))

            resolution.shouldBeInstanceOf<Resolution.Resolved<Server>>().leases shouldContainExactly
                mapOf(PASSWORD_POINTER to 2.minutes)
            vault.requests shouldContainExactly listOf(LOCATOR)
        }

        test("stays text at a property that is no secret") {
            val resolution = resolve("host: $REFERENCE\n")

            resolution.shouldBeInstanceOf<Resolution.Resolved<Server>>().value.host shouldBe REFERENCE
        }
    }

    context("an unresolved reference") {
        test("rejects the configuration when no resolver handles the scheme, nothing is stored or the resolver fails") {
            val vault = FakeSecrets(VAULT, mapOf(LOCATOR to PASSWORD))
            val resolver = SERVER.resolver { secrets(vault) }
            val texts = listOf(
                $$"database:\n  password: ${file:db}\n",
                $$"database:\n  password: ${vault:missing}\n",
                $$"database:\n  password: ${vault:$${FakeSecrets.BROKEN}}\n",
                $$"database:\n  password: ${vault:$${FakeSecrets.FAILING}}\n",
            )

            texts.forEach { text ->
                val resolution = resolver.resolve(listOf(layerOf(SERVER, text)))
                val diagnostic = resolution.shouldBeInstanceOf<Resolution.Rejected>().diagnostics.single()
                diagnostic.code shouldBe ConfigurationViolationCodes.UNRESOLVED_REFERENCE
                diagnostic.pointer shouldBe PASSWORD_POINTER
                diagnostic.message shouldNotContain "missing"
            }
        }

        test("rejects the configuration when the resolver does not answer in time") {
            val slow = FakeSecrets(VAULT, mapOf(LOCATOR to PASSWORD), latency = 1.minutes)
            val resolver = SERVER.resolver {
                secrets(slow)
                secretTimeout = 1.seconds
            }

            val resolution = resolver.resolve(listOf(layerOf(SERVER, $$"database:\n  password: ${vault:db}\n")))

            codesOf(resolution) shouldContainExactly listOf(ConfigurationViolationCodes.UNRESOLVED_REFERENCE)
        }

        test("is untrusted when it comes from the environment or an override") {
            val variables = environmentOf(mapOf("APP_DATABASE__PASSWORD" to REFERENCE))
            val environment = ConfigLayers.environment(SERVER, "APP", variables).layers
            val overrides = ConfigLayers.overrides(SERVER, mapOf(JsonPointer.of("tokens", "0") to REFERENCE)).layers

            val resolution = resolve("host: x\n", environment + overrides)

            codesOf(resolution) shouldContainExactly List(2) { ConfigurationViolationCodes.UNTRUSTED_REFERENCE }
        }

        test("is resolved up to the limit and the rest are refused") {
            val atLimit = "tokens:\n" + "  - $REFERENCE\n".repeat(ConfigurationLimits.MAX_SECRET_REFERENCES)
            val beyond = "$atLimit  - $REFERENCE\n"

            resolve(atLimit).shouldBeInstanceOf<Resolution.Resolved<Server>>()
            codesOf(resolve(beyond)) shouldContainExactly listOf(ConfigurationViolationCodes.TOO_MANY)
        }
    }

    context("a secret in plain text") {
        test("is warned about by default and its text listed") {
            val resolution = resolve("database:\n  password: $PASSWORD\n")

            val resolved = resolution.shouldBeInstanceOf<Resolution.Resolved<Server>>()
            val diagnostic = resolved.diagnostics.single()
            diagnostic.code shouldBe ConfigurationViolationCodes.PLAINTEXT_SECRET
            diagnostic.severity shouldBe Severity.Warning
            diagnostic.toString() shouldNotContain PASSWORD
            resolved.plaintext.map { origin -> origin.name } shouldContainExactly listOf("server.yaml")
        }

        test("is refused or allowed as the policy says, and never counted from the defaults or the environment") {
            val refusing = configuration<Server>("server") { policies { onPlaintextSecret = OnPlaintextSecret.Refuse } }
            val allowing = configuration<Server>("server") { policies { onPlaintextSecret = OnPlaintextSecret.Allow } }
            val text = "database:\n  password: $PASSWORD\n"
            val variables = environmentOf(mapOf("APP_TOKENS__0" to PASSWORD))

            val refused = refusing.resolver().resolve(listOf(layerOf(refusing, text)))
            val allowed = allowing.resolver().resolve(listOf(layerOf(allowing, text)))
            val defaults = SERVER.resolver().resolve(ConfigLayers.environment(SERVER, "APP", variables).layers)

            refused.shouldBeInstanceOf<Resolution.Rejected>()
            allowed.shouldBeInstanceOf<Resolution.Resolved<Server>>().diagnostics.shouldBeEmpty()
            val resolved = defaults.shouldBeInstanceOf<Resolution.Resolved<Server>>()
            resolved.plaintext.shouldBeEmpty()
            resolved.origins.originOf(JsonPointer.of("tokens", "0")) shouldBe ConfigOrigin.Environment("APP_TOKENS__0")
        }
    }

    context("a resolved secret") {
        test("never appears in the merged tree, a diagnostic, a toString or an encoding of the value") {
            checkAll(Arb.list(Arb.string(minSize = 8, maxSize = 24), range = 1..4)) { values ->
                val variables = values.mapIndexed { index, value -> "S$index" to "secret-$value" }.toMap()
                val resolver = SERVER.resolver { secrets(environmentSecrets(environmentOf(variables))) }
                val tokens = variables.keys.joinToString(separator = "") { name -> $$"  - ${env:$$name}\n" }
                val keys = variables.keys.joinToString(separator = "") { name -> $$"  $$name: ${env:$$name}\n" }
                val text = linesOf(
                    "tokens:",
                    "${tokens}keys:",
                    "${keys}database:",
                    $$"  password: ${env:S0}",
                    "port: 0x",
                )

                val resolution = resolver.resolve(listOf(layerOf(SERVER, "tokens:\n${tokens}keys:\n$keys")))
                val rejected = resolver.resolve(listOf(layerOf(SERVER, text)))

                val resolved = resolution.shouldBeInstanceOf<Resolution.Resolved<Server>>()
                val shown = listOf(
                    Yaml.Default.emit(resolved.node),
                    resolved.toString(),
                    resolved.value.toString(),
                    yamlFormat().encodeToString(Server.serializer(), resolved.value),
                    rejected.diagnostics.joinToString(),
                    rejected.toString(),
                )
                variables.values.forEach { secret -> shown.forEach { text -> text shouldNotContain secret } }
                resolved.value.tokens.map(Secret::reveal) shouldContainExactly variables.values.toList()
            }
        }
    }
})
