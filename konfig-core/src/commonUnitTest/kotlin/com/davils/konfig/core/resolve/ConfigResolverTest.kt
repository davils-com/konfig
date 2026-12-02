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

import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.core.node.yamlSequence
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.configuration
import com.davils.konfig.core.fixture.Bounded
import com.davils.konfig.core.fixture.Drawing
import com.davils.konfig.core.fixture.Figure
import com.davils.konfig.core.fixture.Forest
import com.davils.konfig.core.fixture.NamedResolver
import com.davils.konfig.core.fixture.Required
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.Server
import com.davils.konfig.core.fixture.Tree
import com.davils.konfig.core.fixture.environmentOf
import com.davils.konfig.core.fixture.layerOf
import com.davils.konfig.core.fixture.linesOf
import com.davils.konfig.core.layer.ConfigLayer
import com.davils.konfig.core.layer.ConfigLayers
import com.davils.konfig.core.layer.LayerRole
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.core.policy.OnUnknown
import com.davils.konfig.core.validated
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.core.validation.violation.Severity
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration

private const val SERVER_TEXT: String = "server"
private const val ROUTES_TEXT: String = "routes:"
private const val NAME_A_TEXT: String = "  - name: a"
private const val LABELS_TEXT: String = "labels"

private const val HOST: String = "host: example.org\n"
private const val SYSTEM_TEXT: String = "system.yaml"
private const val PROFILE_TEXT: String = "server.dev.yaml"
private const val TYPO: String = "hots: example.org\n"
private const val PROFILE_PORT: Int = 3
private const val OVERRIDE_PORT: Int = 7070
private const val ENVIRONMENT_PORT: Int = 6060

private val HOST_POINTER: JsonPointer = JsonPointer.of("host")
private val PORT_POINTER: JsonPointer = JsonPointer.of("port")

private suspend fun resolvedOf(layers: List<ConfigLayer>): Resolution.Resolved<Server> {
    val resolution = SERVER.resolver().resolve(layers)
    return resolution.shouldBeInstanceOf<Resolution.Resolved<Server>>()
}

private suspend fun rejectedOf(layers: List<ConfigLayer>): Resolution.Rejected {
    val resolution = SERVER.resolver().resolve(layers)
    return resolution.shouldBeInstanceOf<Resolution.Rejected>()
}

class ConfigResolverTest : FunSpec({
    context("the order of layers") {
        test("takes the defaults of the model where no layer sets a value") {
            val resolved = resolvedOf(listOf(layerOf(SERVER, HOST)))

            resolved.value shouldBe Server(host = "example.org")
            resolved.origins.originOf(HOST_POINTER).shouldBeInstanceOf<ConfigOrigin.Document>()
            resolved.origins.originOf(PORT_POINTER) shouldBe ConfigOrigin.Default
            resolved.diagnostics.shouldBeEmpty()
        }

        test("lets a later scope, a profile, the environment and an override win in that order") {
            val system = layerOf(
                definition = SERVER,
                text = "host: system\nport: 1\n",
                name = SYSTEM_TEXT,
                scope = ConfigScope.System,
            )
            val user = layerOf(SERVER, "host: user\nport: 2\n")
            val profile = layerOf(definition = SERVER, text = "port: 3\n", name = PROFILE_TEXT).let { layer ->
                ConfigLayer(
                    origin = layer.origin,
                    role = LayerRole.Profile,
                    content = layer.content,
                    document = layer.document,
                )
            }
            val variables = environmentOf(mapOf("APP_PORT" to ENVIRONMENT_PORT.toString()))
            val environment = ConfigLayers.environment(SERVER, "APP", variables).layers
            val overrides = ConfigLayers.overrides(SERVER, mapOf(PORT_POINTER to OVERRIDE_PORT.toString())).layers

            resolvedOf(listOf(system, user, profile)).value.port shouldBe PROFILE_PORT
            resolvedOf(listOf(system, user, profile) + environment).value.port shouldBe ENVIRONMENT_PORT
            val everything = buildList {
                addAll(overrides)
                add(system)
                add(user)
                add(profile)
                addAll(environment)
            }
            val all = resolvedOf(everything)
            all.value.port shouldBe OVERRIDE_PORT
            all.value.host shouldBe "user"
            all.origins.originOf(PORT_POINTER) shouldBe ConfigOrigin.Override
        }

        test("merges a layer of defaults beneath every text, wherever it is handed over") {
            val text = layerOf(SERVER, "port: 2\n")
            val shipped = ConfigLayer(
                origin = ConfigOrigin.Document("defaults.yaml", ConfigScope.System),
                role = LayerRole.Defaults,
                content = yamlMapping {
                    "port" to yamlScalar(1)
                    "host" to yamlScalar("shipped")
                },
            )

            val resolved = resolvedOf(listOf(text, shipped))

            resolved.value.port shouldBe 2
            resolved.value.host shouldBe "shipped"
            resolved.origins.layerOf(HOST_POINTER) shouldBe 1
        }

        test("prefers the defaults handed to the resolver over those of the model") {
            val resolver = SERVER.resolver { defaults = Server(host = "handed") }

            val resolution = resolver.resolve(emptyList())

            resolution.shouldBeInstanceOf<Resolution.Resolved<Server>>().value.host shouldBe "handed"
            resolver.toString() shouldContain SERVER_TEXT
        }

        test("removes an inherited value marked with !delete so that the defaults apply") {
            val system = layerOf(
                definition = SERVER,
                text = "host: system\n",
                name = SYSTEM_TEXT,
                scope = ConfigScope.System,
            )
            val user = layerOf(SERVER, "host: !delete\n")

            resolvedOf(listOf(system, user)).value.host shouldBe "localhost"
        }

        test("merges lists by key or by appending where the model says so") {
            val system = layerOf(
                definition = SERVER,
                text = linesOf(ROUTES_TEXT, NAME_A_TEXT, "    target: /a", "  - name: b", "tags: [one]"),
                name = SYSTEM_TEXT,
                scope = ConfigScope.System,
            )
            val user =
                layerOf(
                    SERVER,
                    linesOf(ROUTES_TEXT, NAME_A_TEXT, "    target: /changed", "tags: [two]"),
                )

            val value = resolvedOf(listOf(system, user)).value

            value.routes.map { route -> route.target } shouldContainExactly listOf("/changed", "/")
            value.tags shouldContainExactly listOf("one", "two")
        }

        test("reports an override that does not reach a place of the configuration") {
            val overrides = ConfigLayers.overrides(SERVER, mapOf(JsonPointer.of("tags", "5") to "x")).layers

            val rejected = rejectedOf(listOf(layerOf(SERVER, "tags: [one]\n")) + overrides)

            rejected.diagnostics.map { diagnostic -> diagnostic.code } shouldContainExactly
                listOf(ConfigurationViolationCodes.UNREACHABLE)
        }

        test("rejects more layers than allowed") {
            val layer = ConfigLayers.overrides(SERVER, mapOf(HOST_POINTER to "x")).layers.single()

            val rejected = rejectedOf(List(ConfigurationLimits.MAX_LAYERS + 1) { layer })

            rejected.diagnostics.first().code shouldBe ConfigurationViolationCodes.TOO_MANY
            resolvedOf(List(ConfigurationLimits.MAX_LAYERS) { layer }).value.host shouldBe "x"
        }

        test("rejects layers whose merge exceeds the limits of the definition") {
            val shallow = configuration<Server>(SERVER_TEXT) { limits { maxDepth = 2 } }
            val deep = ConfigLayer(
                origin = ConfigOrigin.Document(SYSTEM_TEXT, ConfigScope.System),
                role = LayerRole.Root,
                content = yamlMapping { LABELS_TEXT to yamlMapping { "a" to yamlMapping { "b" to yamlScalar(1) } } },
            )

            val resolution = shallow.resolver().resolve(listOf(deep))

            val rejected = resolution.shouldBeInstanceOf<Resolution.Rejected>()
            rejected.diagnostics.first().code shouldBe ConfigurationViolationCodes.TOO_LARGE
        }
    }

    context("unknown keys") {
        test("warns with suggestions by default and lists the key") {
            val resolved = resolvedOf(listOf(layerOf(SERVER, TYPO)))

            val diagnostic = resolved.diagnostics.single()
            diagnostic.code shouldBe ConfigurationViolationCodes.UNKNOWN
            diagnostic.severity shouldBe Severity.Warning
            diagnostic.message shouldContain "host"
            resolved.unknown shouldContainExactly listOf(JsonPointer.of("hots"))
        }

        test("keeps a key silently, fails on it or drops it as the policy says") {
            val keeping = configuration<Server>(SERVER_TEXT) { policies { onUnknown = OnUnknown.Keep } }
            val failing = configuration<Server>(SERVER_TEXT) { policies { onUnknown = OnUnknown.Fail } }
            val dropping = configuration<Server>(SERVER_TEXT) { policies { onUnknown = OnUnknown.Drop } }

            val kept = keeping.resolver().resolve(listOf(layerOf(keeping, TYPO)))
            val failed = failing.resolver().resolve(listOf(layerOf(failing, TYPO)))
            val dropped = dropping.resolver().resolve(listOf(layerOf(dropping, TYPO)))

            kept.diagnostics.shouldBeEmpty()
            failed.shouldBeInstanceOf<Resolution.Rejected>()
            dropped.shouldBeInstanceOf<Resolution.Resolved<Server>>().unknown shouldContainExactly
                listOf(JsonPointer.of("hots"))
        }

        test("reports unknown keys in nested classes, list items and sealed values, bounded in number") {
            val text = buildString {
                append(
                    linesOf("database:", "  usr: x", ROUTES_TEXT, NAME_A_TEXT, "    tagret: b"),
                )
                repeat(ConfigurationLimits.MAX_DIAGNOSTICS + 1) { index -> append("extra$index: 1\n") }
            }

            val resolved = resolvedOf(listOf(layerOf(SERVER, text)))

            resolved.unknown.take(2) shouldContainExactly listOf(
                JsonPointer.of("database", "usr"),
                JsonPointer.of("routes", "0", "tagret"),
            )
            resolved.diagnostics.size shouldBe ConfigurationLimits.MAX_DIAGNOSTICS + 1
            resolved.diagnostics.last().message shouldContain "further findings"
        }
    }

    context("decoding and validation") {
        test("rejects a value of the wrong type at its pointer and location") {
            val rejected = rejectedOf(listOf(layerOf(SERVER, "port: abc\n")))

            val diagnostic = rejected.diagnostics.single()
            diagnostic.code shouldBe ConfigurationViolationCodes.TYPE
            diagnostic.pointer shouldBe PORT_POINTER
            diagnostic.location?.line shouldBe 1
            diagnostic.message shouldBe "The value is string but must be integer"
        }

        test("rejects a missing required value and an unknown constant") {
            val missing = rejectedOf(listOf(layerOf(SERVER, "routes:\n  - target: /\n")))
            val unknown = rejectedOf(listOf(layerOf(SERVER, "mode: Slow\n")))

            missing.diagnostics.single().code shouldBe ConfigurationViolationCodes.MISSING
            unknown.diagnostics.single().code shouldBe ConfigurationViolationCodes.INVALID
        }

        test("validates a value that is Validatable through its own rules") {
            val bounded = configuration<Bounded>("bounded") { validated() }

            val rejected = bounded.resolver().resolve(listOf(layerOf(bounded, "port: 70000\n")))
            val accepted = bounded.resolver().resolve(listOf(layerOf(bounded, "port: 443\n")))

            val diagnostic = rejected.shouldBeInstanceOf<Resolution.Rejected>().diagnostics.single()
            diagnostic.pointer shouldBe PORT_POINTER
            diagnostic.code shouldBe Bounded.OUT_OF_RANGE
            diagnostic.location?.line shouldBe 1
            accepted.shouldBeInstanceOf<Resolution.Resolved<Bounded>>().value shouldBe Bounded(port = 443)
        }

        test("maps every segment of a violation path to a pointer and keeps warnings") {
            val checked = configuration<Server>(SERVER_TEXT) {
                validation { value ->
                    within(Server::labels) { if (value.labels.isNotEmpty()) warn("has labels") }
                    each(Server::routes, value.routes) { route -> if (route.target == "/") warn("is the root") }
                    each(Server::labels, value.labels) { warn("is a label") }
                }
            }

            val resolution = checked.resolver().resolve(
                listOf(layerOf(checked, "routes: [{name: a}]\nlabels: {k: v}\n")),
            )

            val pointers = resolution.shouldBeInstanceOf<Resolution.Resolved<Server>>().diagnostics.map { it.pointer }
            pointers shouldContainExactly listOf(
                JsonPointer.of(LABELS_TEXT),
                JsonPointer.of("routes", "0"),
                JsonPointer.of(LABELS_TEXT, "k"),
            )
        }

        test("rejects the value when the validation throws, naming only the type of the exception") {
            val throwing = configuration<Server>(SERVER_TEXT) { validation { _ -> error("secret value hunter2") } }

            val resolution = throwing.resolver().resolve(emptyList())

            val diagnostic = resolution.shouldBeInstanceOf<Resolution.Rejected>().diagnostics.single()
            diagnostic.message shouldBe "The validation failed with IllegalStateException"
        }
    }

    context("the resolver") {
        test("refuses a timeout out of range, a repeated scheme, a malformed scheme and too many resolvers") {
            val resolvers = List(ConfigurationLimits.MAX_SECRET_RESOLVERS + 1) { index -> NamedResolver("s$index") }

            shouldThrow<ValidationException> { SERVER.resolver { secretTimeout = Duration.ZERO } }
            shouldThrow<ValidationException> {
                SERVER.resolver { secretTimeout = ConfigurationLimits.MAX_SECRET_TIMEOUT * 2 }
            }
            shouldThrow<ValidationException> {
                SERVER.resolver {
                    secrets(NamedResolver("env"))
                    secrets(NamedResolver("env"))
                }
            }
            shouldThrow<ValidationException> { SERVER.resolver { secrets(NamedResolver("Env")) } }
            shouldThrow<ValidationException> { SERVER.resolver { resolvers.forEach(::secrets) } }
            SERVER.resolver { resolvers.drop(1).forEach(::secrets) }.resolvers.size shouldBe
                ConfigurationLimits.MAX_SECRET_RESOLVERS
        }
    }

    context("edge cases") {
        test("rejects a value nested deeper than the schema evaluates as undecided") {
            val tree = configuration<Tree>("tree")
            val deep = (0..ConfigurationLimits.HARD_DEPTH).fold(yamlMapping(emptyList())) { node, _ ->
                yamlMapping { "children" to yamlSequence(listOf(node)) }
            }

            val resolution = tree.resolver().resolve(
                listOf(ConfigLayer(origin = ConfigOrigin.Override, role = LayerRole.Override, content = deep)),
            )

            val diagnostics = resolution.shouldBeInstanceOf<Resolution.Rejected>().diagnostics
            diagnostics.map { diagnostic -> diagnostic.code } shouldContain ConfigurationViolationCodes.UNDECIDED
        }

        test("names an exception without a name as an exception") {
            val throwing = configuration<Server>(SERVER_TEXT) {
                validation { _ -> throw object : IllegalStateException("hidden") {} }
            }

            val resolution = throwing.resolver().resolve(emptyList())

            resolution.diagnostics.single().message shouldStartWith "The validation failed with"
        }

        test("rejects a model whose required values no layer sets") {
            val required = configuration<Required>("required")
            val resolution = required.resolver().resolve(emptyList())

            val codes = resolution.shouldBeInstanceOf<Resolution.Rejected>().diagnostics.map { diagnostic ->
                diagnostic.code
            }
            codes
                .distinct() shouldContainExactly
                listOf(ConfigurationViolationCodes.MISSING)
        }

        test("knows no origin when the merge failed and no location for a value of the environment") {
            val shallow = configuration<Server>(SERVER_TEXT) { limits { maxDepth = 2 } }
            val deep = ConfigLayer(
                origin = ConfigOrigin.Document(SYSTEM_TEXT, ConfigScope.System),
                role = LayerRole.Root,
                content = yamlMapping { LABELS_TEXT to yamlMapping { "a" to yamlMapping { "b" to yamlScalar(1) } } },
            )
            val variables = environmentOf(mapOf("APP_PORT" to "1"))

            val failed = shallow.resolver().resolve(listOf(deep))
            val resolved = resolvedOf(ConfigLayers.environment(SERVER, "APP", variables).layers)

            failed.origins.originOf(JsonPointer.of(LABELS_TEXT)) shouldBe ConfigOrigin.Default
            failed.origins.toString() shouldBe "ConfigOrigins(layers=1)"
            resolved.origins.locationOf(PORT_POINTER) shouldBe null
            resolved.origins.locationOf(HOST_POINTER) shouldBe null
        }

        test("decodes a sealed value by its type and rejects one without a type") {
            val drawing = configuration<Drawing>("drawing")

            val typed = drawing.resolver().resolve(
                listOf(
                    layerOf(
                        drawing,
                        linesOf("shape:", "  type: square", "  side: 2"),
                    ),
                ),
            )
            val untyped = drawing.resolver().resolve(listOf(layerOf(drawing, "shape:\n  side: 2\n")))

            typed.shouldBeInstanceOf<Resolution.Resolved<Drawing>>().value.shape shouldBe Figure.Square(side = 2)
            val codes = untyped.shouldBeInstanceOf<Resolution.Rejected>().diagnostics.map { diagnostic ->
                diagnostic.code
            }
            codes shouldContain ConfigurationViolationCodes.TYPE
        }

        test("rejects values of an unexpected shape and places a value without a text at the root") {
            val text =
                layerOf(
                    SERVER,
                    linesOf("routes: abc", "database: 1", "labels: [a]", "keys: {[a]: b}"),
                )
            val forest = configuration<Forest>("forest")
            val thing = JsonPointer.of("thing")
            val numbers = JsonPointer.of("numbers", "abc")
            val placeless = ConfigLayer(
                origin = ConfigOrigin.Override,
                role = LayerRole.Override,
                content = yamlMapping { "x" to 1 },
                at = thing,
            )

            val shapes = rejectedOf(listOf(text))
            val located = forest.resolver().resolve(listOf(layerOf(forest, linesOf("numbers:", "  abc: x"))))
            val root = forest.resolver().resolve(listOf(placeless))

            shapes.diagnostics.map { diagnostic -> diagnostic.code }.distinct() shouldContainExactly
                listOf(ConfigurationViolationCodes.TYPE)
            located
                .shouldBeInstanceOf<Resolution.Rejected>()
                .diagnostics
                .first()
                .pointer shouldBe numbers
            root
                .shouldBeInstanceOf<Resolution.Rejected>()
                .diagnostics
                .first()
                .pointer shouldBe JsonPointer.ROOT
        }
    }

    context("overrides that do not fit") {
        test("are refused through a scalar and at a token that is no index, and set through a null") {
            val text =
                layerOf(
                    SERVER,
                    linesOf("host: a", "tags: [x]", "timeout: ~"),
                )
            val pointers = listOf(
                JsonPointer.of("host", "x"),
                JsonPointer.of("tags", "x"),
                JsonPointer.of("timeout", "x"),
            )

            val codes = pointers.map { pointer ->
                val overrides = ConfigLayers.overrides(SERVER, mapOf(pointer to "1")).layers
                rejectedOf(listOf(text) + overrides).diagnostics.first().code
            }

            codes shouldContainExactly listOf(
                ConfigurationViolationCodes.UNREACHABLE,
                ConfigurationViolationCodes.UNREACHABLE,
                ConfigurationViolationCodes.TYPE,
            )
        }

        test("leave no place to locate when the merge failed") {
            val shallow = configuration<Server>(SERVER_TEXT) { limits { maxDepth = 2 } }
            val deep = ConfigLayer(
                origin = ConfigOrigin.Document(SYSTEM_TEXT, ConfigScope.System),
                role = LayerRole.Root,
                content = yamlMapping { LABELS_TEXT to yamlMapping { "a" to yamlMapping { "b" to yamlScalar(1) } } },
            )

            val failed = shallow.resolver().resolve(listOf(deep))

            failed.origins.locationOf(JsonPointer.of(LABELS_TEXT)) shouldBe null
            failed.origins.beneath(1) shouldBe yamlMapping(emptyList())
        }
    }
})
