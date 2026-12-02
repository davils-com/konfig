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

package com.davils.konfig.core.layer

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.yamlNull
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.knot.environment.Environment
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.configuration
import com.davils.konfig.core.fixture.Collide
import com.davils.konfig.core.fixture.Forest
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.Server
import com.davils.konfig.core.fixture.environmentOf
import com.davils.konfig.core.fixture.layerOf
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.resolve.Resolution
import com.davils.konfig.core.resolve.resolver
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

private const val APP_RATIO_TEXT: String = "APP_RATIO"

private const val PREFIX: String = "APP"
private const val PORT_VALUE: Int = 9090
private const val RATIO_VALUE: Double = 0.25
private const val PORT_VARIABLE: String = "APP_PORT"
private const val HOST_VARIABLE: String = "APP_HOST"

private fun readingOf(variables: Map<String, String>): LayerReading =
    ConfigLayers.environment(SERVER, PREFIX, environmentOf(variables))

private fun valuesOf(variables: Map<String, String>): Map<JsonPointer, YamlNode> =
    readingOf(variables).layers.associate { layer -> layer.at to layer.content }

class ConfigLayersTest : FunSpec({
    context("names") {
        test("joins the tokens of a pointer in upper snake case with two underscores") {
            ConfigLayers.variableOf(PREFIX, JsonPointer.of("database", "maxPool")) shouldBe "APP_DATABASE__MAX_POOL"
            ConfigLayers.variableOf("MY_APP", JsonPointer.of("servers", "0", "host2Name")) shouldBe
                "MY_APP_SERVERS__0__HOST2_NAME"
        }

        test("accepts only an upper snake case prefix within its limit") {
            val longest = "A".repeat(ConfigurationLimits.MAX_PREFIX_LENGTH)

            ConfigLayers.isValidPrefix(longest) shouldBe true
            listOf("", "app", "1APP", "APP_", "A__B", "A-B", longest + "A").forEach { prefix ->
                ConfigLayers.isValidPrefix(prefix) shouldBe false
            }
            shouldThrow<IllegalArgumentException> { ConfigLayers.variableOf("app", JsonPointer.ROOT) }
            shouldThrow<IllegalArgumentException> {
                ConfigLayers.environment(SERVER, "app", environmentOf(emptyMap()))
            }.message shouldContain "\"app\""
        }
    }

    context("the environment") {
        test("reads each value by the kind of its property, never as YAML") {
            val values = valuesOf(
                mapOf(
                    HOST_VARIABLE to "[not, a, list]",
                    PORT_VARIABLE to "9090",
                    APP_RATIO_TEXT to "0.25",
                    "APP_IS_SECURE" to "TRUE",
                    "APP_MODE" to "Safe",
                    "APP_TIMEOUT" to "",
                    "APP_DATABASE__PASSWORD" to "",
                ),
            )

            values shouldBe mapOf(
                JsonPointer.of("database", "password") to yamlScalar(""),
                JsonPointer.of("host") to yamlScalar("[not, a, list]"),
                JsonPointer.of("isSecure") to yamlScalar(true),
                JsonPointer.of("mode") to yamlScalar("Safe"),
                JsonPointer.of("port") to yamlScalar(PORT_VALUE),
                JsonPointer.of("ratio") to yamlScalar(RATIO_VALUE),
                JsonPointer.of("timeout") to yamlNull(),
            )
        }

        test("keeps a value that does not fit as text, so that the resolution rejects it at its pointer") {
            val variables = mapOf(PORT_VARIABLE to "lots", "APP_IS_SECURE" to "yes", APP_RATIO_TEXT to "NaN")
            val layers = readingOf(variables).layers

            val resolution = SERVER.resolver().resolve(layers)

            val diagnostics = resolution.shouldBeInstanceOf<Resolution.Rejected>().diagnostics
            diagnostics.map { diagnostic -> diagnostic.code }.distinct() shouldContainExactly
                listOf(ConfigurationViolationCodes.TYPE)
            diagnostics.joinToString() shouldNotContain "lots"
        }

        test("reaches the items of lists and the keys of maps, within the highest index") {
            val values = valuesOf(
                mapOf(
                    "APP_TAGS__0" to "a",
                    "APP_ROUTES__1__TARGET" to "/b",
                    "APP_LABELS__TEAM" to "core",
                    "APP_TAGS__${ConfigurationLimits.MAX_OVERRIDE_INDEX}" to "last",
                    "APP_TAGS__${ConfigurationLimits.MAX_OVERRIDE_INDEX + 1}" to "beyond",
                    "APP_TAGS__01" to "padded",
                ),
            )

            values.keys shouldContainExactly setOf(
                JsonPointer.of("labels", "team"),
                JsonPointer.of("routes", "1", "target"),
                JsonPointer.of("tags", "0"),
                JsonPointer.of("tags", ConfigurationLimits.MAX_OVERRIDE_INDEX.toString()),
            )
        }

        test("sets an item of a list the texts hold and reports one beyond its end") {
            val text = layerOf(SERVER, "routes:\n  - name: a\n")
            val within = readingOf(mapOf("APP_ROUTES__0__TARGET" to "/a")).layers
            val beyond = readingOf(mapOf("APP_ROUTES__3__TARGET" to "/a")).layers

            val resolved = SERVER.resolver().resolve(listOf(text) + within)
            val rejected = SERVER.resolver().resolve(listOf(text) + beyond)

            val routes = resolved.shouldBeInstanceOf<Resolution.Resolved<Server>>().value.routes
            routes
                .single()
                .target shouldBe "/a"
            rejected
                .shouldBeInstanceOf<Resolution.Rejected>()
                .diagnostics
                .single()
                .code shouldBe
                ConfigurationViolationCodes.UNREACHABLE
        }

        test("ignores variables of other prefixes, of no property, of containers and of colliding properties") {
            val collide = configuration<Collide>("collide")
            val variables = environmentOf(
                mapOf(
                    "OTHER_PORT" to "1",
                    "APP_NOTHING" to "1",
                    "APP_DATABASE" to "1",
                    "APP_PORT__EXTRA" to "1",
                    "APP_" to "1",
                    "APP_FOO_BAR" to "1",
                    "APP_VALUE" to "1",
                ),
            )

            readingOf(mapOf("OTHER_PORT" to "1", "APP_NOTHING" to "1", "APP_DATABASE" to "1")).layers.shouldBeEmpty()
            val layers = ConfigLayers.environment(collide, PREFIX, variables).layers
            layers.map { layer -> layer.at } shouldContainExactly listOf(JsonPointer.of("value"))
            collide.environmentCollisions shouldContainExactly listOf(
                JsonPointer.of("fooBar"),
                JsonPointer.of("foo_bar"),
            )
        }

        test("reads the variables up to the limit of the definition and reports the rest once") {
            val limited = configuration<Server>("server") { limits { maxEnvironmentOverrides = 2 } }
            val atLimit = mapOf(HOST_VARIABLE to "a", PORT_VARIABLE to "1")
            val beyond = atLimit + (APP_RATIO_TEXT to "1")

            val within = ConfigLayers.environment(limited, PREFIX, environmentOf(atLimit))
            val over = ConfigLayers.environment(limited, PREFIX, environmentOf(beyond))

            within.diagnostics.shouldBeEmpty()
            over.layers.size shouldBe 2
            over.diagnostics.single().code shouldBe ConfigurationViolationCodes.TOO_MANY
            over.toString() shouldBe "LayerReading(layers=2, diagnostics=1)"
        }

        test("never shows the value of a variable") {
            checkAll(Arb.string(minSize = 4, maxSize = 32)) { generated ->
                val value = "v$generated"
                val reading = readingOf(mapOf(HOST_VARIABLE to value))

                val layer = reading.layers.single()
                layer.origin shouldBe ConfigOrigin.Environment(HOST_VARIABLE)
                layer.toString() shouldNotContain value
                layer.origin.toString() shouldNotContain value
            }
        }
    }

    context("overrides") {
        test("reads each override by the kind of its property and keeps an unknown one as text") {
            val reading = ConfigLayers.overrides(
                SERVER,
                mapOf(JsonPointer.of("port") to "1", JsonPointer.of("unknown") to "2"),
            )

            reading.layers.map { layer -> layer.content } shouldContainExactly listOf(yamlScalar(1), yamlScalar("2"))
            reading.layers.map { layer -> layer.role }.distinct() shouldContainExactly listOf(LayerRole.Override)
        }

        test("reads overrides up to the limit and reports the rest once") {
            val atLimit = List(
                ConfigurationLimits.MAX_OVERRIDES,
            ) { index -> JsonPointer.of("labels", "k$index") to "v" }

            val within = ConfigLayers.overrides(SERVER, atLimit.toMap())
            val over = ConfigLayers.overrides(SERVER, (atLimit + (JsonPointer.of("host") to "x")).toMap())

            within.diagnostics.shouldBeEmpty()
            over.layers.size shouldBe ConfigurationLimits.MAX_OVERRIDES
            over.diagnostics.single().code shouldBe ConfigurationViolationCodes.TOO_MANY
        }
    }

    context("edges of the environment") {
        test("skips a name whose variable is gone and reads empty or malformed values as text") {
            val vanishing = object : Environment {
                override val names: Set<String> = setOf(HOST_VARIABLE)

                override fun variable(name: String): String? = null
            }
            val values = valuesOf(mapOf(PORT_VARIABLE to "", APP_RATIO_TEXT to "x", "APP_ROUTES__0__TOKEN" to ""))

            ConfigLayers.environment(SERVER, PREFIX, vanishing).layers.shouldBeEmpty()
            values shouldBe mapOf(
                JsonPointer.of("port") to yamlScalar(""),
                JsonPointer.of("ratio") to yamlScalar("x"),
                JsonPointer.of("routes", "0", "token") to yamlScalar(""),
            )
        }

        test("reaches no property with an invalid word, a key of another kind, an empty key or a sealed value") {
            val forest = configuration<Forest>("forest")
            val variables = mapOf(
                "APP__HIDDEN" to "1",
                "APP_NUMBERS__1" to "a",
                "APP_GROUPS__" to "a",
                "APP_ODD__A_B" to "1",
                "APP_LABEL" to "text",
            )

            val layers = ConfigLayers.environment(forest, PREFIX, environmentOf(variables)).layers

            layers.map { layer -> layer.at } shouldContainExactly listOf(JsonPointer.of("label"))
        }
    }
})
