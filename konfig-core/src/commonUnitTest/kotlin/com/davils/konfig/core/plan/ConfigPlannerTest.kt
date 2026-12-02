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

package com.davils.konfig.core.plan

import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.configuration
import com.davils.konfig.core.fixture.Mode
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.Server
import com.davils.konfig.core.fixture.documentOf
import com.davils.konfig.core.fixture.environmentOf
import com.davils.konfig.core.fixture.layerOf
import com.davils.konfig.core.fixture.linesOf
import com.davils.konfig.core.layer.ConfigLayer
import com.davils.konfig.core.layer.ConfigLayers
import com.davils.konfig.core.layer.LayerRole
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.core.policy.OnPlaintextSecret
import com.davils.konfig.core.resolve.Resolution
import com.davils.konfig.core.resolve.resolver
import com.davils.konfig.core.secret.Secret
import com.davils.konfig.core.secret.environmentSecrets
import com.davils.kore.core.validation.violation.Severity
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

private const val APP_PORT_TEXT: String = "APP_PORT"
private const val HOST_A_TEXT: String = "host: a\n"

private val COMMENTED: String = linesOf("# The server", "host: a.example # where it lives", "", "port: 1 # the port")
private const val SYSTEM_TEXT: String = "system.yaml"
private const val PASSWORD: String = "hunter2-secret"
private const val REFERENCE: String = $$"${env:DB_PASSWORD}"
private val SECRET_TEXT: String = linesOf(
    "tokens:",
    "  - $REFERENCE",
    "keys:",
    "  main: $REFERENCE",
    "database:",
    "  password: $REFERENCE",
)
private const val HIGH_PORT: Int = 9999
private const val DEFAULT_PORT: Int = 8080

private val HOST_POINTER: JsonPointer = JsonPointer.of("host")
private val PORT_POINTER: JsonPointer = JsonPointer.of("port")
private val SECRETS = environmentSecrets(environmentOf(mapOf("DB_PASSWORD" to PASSWORD)))

private suspend fun <T> resolvedOf(definition: ConfigDefinition<T>, layers: List<ConfigLayer>): Resolution.Resolved<T> {
    val resolution = definition.resolver { secrets(SECRETS) }.resolve(layers)
    return resolution.shouldBeInstanceOf<Resolution.Resolved<T>>()
}

class ConfigPlannerTest : FunSpec({
    context("update") {
        test("edits the text of the layer that holds the value and keeps its comments") {
            val resolution = resolvedOf(SERVER, listOf(layerOf(SERVER, COMMENTED)))

            val plan = SERVER.planner().update(resolution, ConfigScope.User, resolution.value.copy(host = "b.example"))

            val write = plan.writes.single()
            write.text shouldBe linesOf(
                $$"$version: 1",
                "# The server",
                "host: b.example # where it lives",
                "",
                "port: 1 # the port",
            )
            write.index shouldBe 0
            plan.changed shouldContainExactly listOf(HOST_POINTER)
            plan.isRejected shouldBe false
            plan.isEmpty shouldBe false
            plan.toString() shouldContain "writes=1"
        }

        test("removes a value that equals what lies beneath unless defaults are written") {
            val resolution = resolvedOf(SERVER, listOf(layerOf(SERVER, COMMENTED)))
            val after = resolution.value.copy(port = DEFAULT_PORT)

            val elided = SERVER.planner().update(resolution, ConfigScope.User, after)
            val written = SERVER.planner(isDefaultElided = false).update(resolution, ConfigScope.User, after)

            elided.writes.single().text shouldNotContain "port"
            written.writes.single().text shouldContain "port: 8080"
        }

        test("writes a new value into the deepest layer of the scope and reports what still overrides it") {
            val variables = environmentOf(mapOf(APP_PORT_TEXT to "1234"))
            val layers = listOf(
                layerOf(SERVER, HOST_A_TEXT),
            ) +
                ConfigLayers.environment(SERVER, "APP", variables).layers
            val resolution = resolvedOf(SERVER, layers)

            val plan = SERVER.planner().update(resolution, ConfigScope.User, resolution.value.copy(port = HIGH_PORT))

            plan.shadowed shouldContainExactly listOf(PORT_POINTER)
            plan.writes.single().content shouldBe documentOf(SERVER, "host: a\nport: 9999\n").content
        }

        test("marks an inherited value that is removed with !delete") {
            val system = layerOf(
                definition = SERVER,
                text = "labels:\n  team: core\n",
                name = SYSTEM_TEXT,
                scope = ConfigScope.System,
            )
            val user = layerOf(SERVER, HOST_A_TEXT)
            val resolution = resolvedOf(SERVER, listOf(system, user))

            val plan = SERVER.planner().update(resolution, ConfigScope.User, resolution.value.copy(labels = emptyMap()))

            val write = plan.writes.single()
            write.text shouldContain "team: !delete"
            val after = resolvedOf(SERVER, listOf(system, user.withContent(write.content)))
            after.value.labels shouldBe emptyMap()
        }

        test("removes a value the target layer holds when the new value lacks it") {
            val resolution =
                resolvedOf(
                    SERVER,
                    listOf(
                        layerOf(
                            SERVER,
                            linesOf("labels:", "  team: core", "  site: berlin"),
                        ),
                    ),
                )

            val plan = SERVER.planner().update(
                resolution,
                ConfigScope.User,
                resolution.value.copy(labels = mapOf("site" to "berlin")),
            )

            plan.writes.single().text shouldNotContain "team"
        }

        test("writes into a text included at a pointer, relative to it") {
            val fragment = documentOf(definition = SERVER, text = "pool: 2\n", name = "database.yaml")
            val layer = ConfigLayer(
                origin = fragment.origin,
                role = LayerRole.Include,
                content = fragment.content,
                at = JsonPointer.of("database"),
                document = fragment,
            )
            val resolution = resolvedOf(SERVER, listOf(layer, layerOf(SERVER, HOST_A_TEXT)))
            val after = resolution.value.copy(database = resolution.value.database.copy(pool = 3))

            val plan = SERVER.planner().update(resolution, ConfigScope.User, after)

            plan.writes.single().index shouldBe 0
            plan.writes.single().text shouldBe $$"$version: 1\npool: 3\n"
        }

        test("writes a new text for a layer that was never read") {
            val empty = ConfigLayer(
                origin = ConfigOrigin.Document("new.yaml", ConfigScope.User),
                role = LayerRole.Root,
                content = yamlMapping(emptyList()),
            )
            val resolution = resolvedOf(SERVER, listOf(empty))

            val plan = SERVER.planner().update(resolution, ConfigScope.User, resolution.value.copy(host = "b"))

            plan.writes.single().text shouldBe $$"$version: 1\nhost: b\n"
        }

        test("is rejected when no layer of the scope can hold a value") {
            val resolution = resolvedOf(SERVER, listOf(layerOf(SERVER, HOST_A_TEXT)))

            val plan = SERVER.planner().update(resolution, ConfigScope.Workspace, resolution.value.copy(host = "b"))

            plan.isRejected shouldBe true
            plan.isEmpty shouldBe true
            plan.diagnostics.single().code shouldBe ConfigurationViolationCodes.NO_TARGET
        }

        test("writes nothing when the value does not change") {
            val resolution = resolvedOf(SERVER, listOf(layerOf(SERVER, HOST_A_TEXT)))

            SERVER.planner().update(resolution, ConfigScope.User, resolution.value).isEmpty shouldBe true
        }
    }

    context("secrets") {
        test("are written back as their references, in lists and maps as well") {
            val resolution = resolvedOf(SERVER, listOf(layerOf(SERVER, SECRET_TEXT)))
            val value = resolution.value
            val after = value.copy(
                tokens = value.tokens + Secret("added"),
                keys = value.keys + ("other" to Secret("added")),
                database = value.database.copy(pool = 2),
            )

            val plan = SERVER.planner().update(resolution, ConfigScope.User, after)

            val text = plan.writes.single().text
            text shouldNotContain PASSWORD
            text shouldContain "- $REFERENCE"
            text shouldContain "main: $REFERENCE"
            text shouldContain "password: $REFERENCE"
            plan.diagnostics.map { diagnostic -> diagnostic.pointer } shouldContainExactly listOf(
                JsonPointer.of("tokens", "1"),
                JsonPointer.of("keys", "other"),
            )
            plan.diagnostics.map { diagnostic -> diagnostic.severity }.distinct() shouldContainExactly listOf(
                Severity.Warning,
            )
        }

        test("are refused in plain text under the policy Refuse and allowed silently under Allow") {
            val refusing = configuration<Server>("server") { policies { onPlaintextSecret = OnPlaintextSecret.Refuse } }
            val allowing = configuration<Server>("server") { policies { onPlaintextSecret = OnPlaintextSecret.Allow } }
            val refused = resolvedOf(refusing, listOf(layerOf(refusing, HOST_A_TEXT)))
            val allowed = resolvedOf(allowing, listOf(layerOf(allowing, HOST_A_TEXT)))
            val secret = Secret("plain")

            val refusal = refusing.planner().update(
                refused,
                ConfigScope.User,
                refused.value.copy(tokens = listOf(secret)),
            )
            val allowance = allowing.planner().update(
                allowed,
                ConfigScope.User,
                allowed.value.copy(tokens = listOf(secret)),
            )

            refusal.isRejected shouldBe true
            refusal.diagnostics.single().code shouldBe ConfigurationViolationCodes.PLAINTEXT_SECRET
            allowance.diagnostics.shouldBeEmpty()
        }

        test("never reach a written text, whatever else changes") {
            val resolution = resolvedOf(SERVER, listOf(layerOf(SERVER, SECRET_TEXT)))
            checkAll(Arb.string(maxSize = 16), Arb.int(min = 1, max = HIGH_PORT)) { host, pool ->
                val value = resolution.value
                val after = value.copy(
                    host = host,
                    tokens = listOf(Secret("x")) + value.tokens,
                    database = value.database.copy(pool = pool),
                )

                val plan = SERVER.planner().update(resolution, ConfigScope.User, after)

                plan.writes.forEach { write -> write.text shouldNotContain PASSWORD }
                plan.diagnostics.joinToString() shouldNotContain PASSWORD
            }
        }
    }

    context("reset and drop") {
        test("reset removes a value from every layer of the scope that holds it") {
            val system = layerOf(
                definition = SERVER,
                text = "host: system\n",
                name = SYSTEM_TEXT,
                scope = ConfigScope.System,
            )
            val user = layerOf(SERVER, "host: user\nport: 1\n")
            val resolution = resolvedOf(SERVER, listOf(system, user))

            val plan = SERVER.planner().reset(resolution.origins, ConfigScope.User, HOST_POINTER)
            val nothing = SERVER.planner().reset(resolution.origins, ConfigScope.User, JsonPointer.of("mode"))

            plan.writes.single().text shouldBe $$"$version: 1\nport: 1\n"
            plan.changed shouldContainExactly listOf(HOST_POINTER)
            nothing.isEmpty shouldBe true
            nothing.changed.shouldBeEmpty()
        }

        test("drop removes values from the texts that set them, whatever their scope") {
            val system = layerOf(
                definition = SERVER,
                text = "hots: system\n",
                name = SYSTEM_TEXT,
                scope = ConfigScope.System,
            )
            val variables = environmentOf(mapOf(APP_PORT_TEXT to "1"))
            val layers = listOf(system) + ConfigLayers.environment(SERVER, "APP", variables).layers
            val resolution = resolvedOf(SERVER, layers)
            val dropped = buildList {
                addAll(resolution.unknown)
                add(PORT_POINTER)
                add(HOST_POINTER)
            }

            val plan = SERVER.planner().drop(resolution.origins, dropped)

            plan.writes.single().text shouldBe $$"$version: 1\n"
            plan.changed shouldContainExactly listOf(JsonPointer.of("hots"))
            SERVER.planner().toString() shouldContain "isDefaultElided=true"
        }
    }

    context("targets") {
        test("writes several values into the main text of the scope rather than an include or a profile") {
            val include = layerOf(definition = SERVER, text = "ratio: 1.5\n", name = "shared.yaml").let { layer ->
                ConfigLayer(
                    origin = layer.origin,
                    role = LayerRole.Include,
                    content = layer.content,
                    document = layer.document,
                )
            }
            val root = layerOf(SERVER, HOST_A_TEXT)
            val safe = "mode: ${Mode.Safe.name}\n"
            val profile = layerOf(definition = SERVER, text = safe, name = "server.dev.yaml").let { layer ->
                ConfigLayer(
                    origin = layer.origin,
                    role = LayerRole.Profile,
                    content = layer.content,
                    document = layer.document,
                )
            }
            val resolution = resolvedOf(SERVER, listOf(include, root, profile))
            val after = resolution.value.copy(
                port = HIGH_PORT,
                isSecure = true,
                mode = Mode.Fast,
            )

            val plan = SERVER.planner().update(resolution, ConfigScope.User, after)

            plan.writes.map { write -> write.index } shouldContainExactly listOf(1, 2)
            plan.writes.first().text shouldBe linesOf($$"$version: 1", "host: a", "port: 9999", "isSecure: true")
        }

        test("leaves a value out that equals what lies beneath, even when a later layer set it") {
            val variables = environmentOf(mapOf(APP_PORT_TEXT to "1234"))
            val layers = listOf(
                layerOf(SERVER, HOST_A_TEXT),
            ) +
                ConfigLayers.environment(SERVER, "APP", variables).layers
            val resolution = resolvedOf(SERVER, layers)

            val plan = SERVER.planner().update(resolution, ConfigScope.User, resolution.value.copy(port = DEFAULT_PORT))

            plan.isEmpty shouldBe true
            plan.shadowed.shouldBeEmpty()
        }

        test("drops several values from one text") {
            val resolution =
                resolvedOf(
                    SERVER,
                    listOf(
                        layerOf(
                            SERVER,
                            linesOf("hots: a", "prot: 1", "host: b"),
                        ),
                    ),
                )

            val plan = SERVER.planner().drop(resolution.origins, resolution.unknown)

            plan.writes.single().text shouldBe $$"$version: 1\nhost: b\n"
        }
    }
})
