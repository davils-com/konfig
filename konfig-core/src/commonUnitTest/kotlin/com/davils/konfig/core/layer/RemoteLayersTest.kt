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
import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.fixture.Database
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.Server
import com.davils.konfig.core.fixture.environmentOf
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.resolve.Resolution
import com.davils.konfig.core.resolve.resolver
import com.davils.kore.testing.HostileFragments
import com.davils.kore.testing.isSafeToShow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val SOURCE: String = "configs/clients"
private const val REVISION: Long = 7L
private const val KEY: String = "k"
private const val HOST: String = "host"
private const val PORT: String = "port"
private const val DATABASE: String = "database"
private const val POOL: String = "pool"
private const val LABELS: String = "labels"
private const val TEAM: String = "team"
private const val OVERRIDE_PORT: Int = 9
private const val MARKER: String = "marked-input"
private const val PROPERTY_ITERATIONS: Int = 200
private const val PAST_DEPTH: Int = ConfigurationLimits.MAX_REMOTE_DEPTH + 8
private const val PAST_KEYS: Int = ConfigurationLimits.MAX_REMOTE_KEYS + 64
private const val PAST_BYTES: Int = ConfigurationLimits.MAX_REMOTE_BYTES + 256
private const val BASELINE_HOST: String = "baseline"
private const val REMOTE_HOST: String = "remote"
private const val BASELINE_POOL: Int = 4
private const val REMOTE_POOL: Int = 8
private const val SECRET_TEXT: String = "hunter2-remote"
private const val TOO_DEEP_FOR_YAML: Int = 80

private val ORIGIN: ConfigOrigin.Remote = ConfigOrigin.Remote(SOURCE, REVISION)
private val BASELINE: Server = Server(host = BASELINE_HOST, database = Database(pool = BASELINE_POOL))
private val UNITS: List<String> = listOf("a", "é", "€", "𝄞")

private fun readingOf(element: JsonElement): LayerReading = ConfigLayers.json(SERVER, element, ORIGIN)

private fun refusalOf(reading: LayerReading): ConfigDiagnostic {
    reading.layers.shouldBeEmpty()
    reading.diagnostics shouldHaveSize 1
    return reading.diagnostics.single()
}

private fun layerOf(element: JsonElement): ConfigLayer {
    val reading = readingOf(element)
    reading.diagnostics.shouldBeEmpty()
    return reading.layers.single()
}

private suspend fun resolutionOf(layers: List<ConfigLayer>): Resolution<Server> =
    SERVER.resolver { defaults = BASELINE }.resolve(layers)

private suspend fun resolvedOf(vararg patches: JsonElement): Resolution.Resolved<Server> =
    resolutionOf(patches.map(::layerOf)).shouldBeInstanceOf<Resolution.Resolved<Server>>()

private suspend fun rejectedOf(layers: List<ConfigLayer>): Resolution.Rejected =
    resolutionOf(layers).shouldBeInstanceOf<Resolution.Rejected>()

class RemoteLayersTest : FunSpec({
    context("reading a merge patch") {
        test("reads an object as one remote layer at the root") {
            val layer = layerOf(objectOf(HOST to JsonPrimitive(REMOTE_HOST)))

            layer.origin shouldBe ORIGIN
            layer.role shouldBe LayerRole.Remote
            layer.at shouldBe JsonPointer.ROOT
            layer.document shouldBe null
        }

        test("refuses a patch that is no object") {
            listOf(JsonArray(emptyList()), JsonPrimitive(REMOTE_HOST), JsonNull).forEach { element ->
                refusalOf(readingOf(element)).code shouldBe ConfigurationViolationCodes.NOT_A_MAPPING
            }
        }

        test("refuses a value that a configuration cannot represent") {
            val refusal = refusalOf(readingOf(objectOf(HOST to JsonPrimitive("\ud800"))))

            refusal.code shouldBe ConfigurationViolationCodes.INVALID
            refusal.isError shouldBe true
        }
    }

    context("limits of a merge patch") {
        test("accepts a patch nested exactly to the deepest level and refuses one level more") {
            layerOf(nested(ConfigurationLimits.MAX_REMOTE_DEPTH).shouldBeInstanceOf<JsonObject>())

            val refusal = refusalOf(readingOf(nested(ConfigurationLimits.MAX_REMOTE_DEPTH + 1)))
            refusal.code shouldBe ConfigurationViolationCodes.TOO_LARGE
            refusal.message shouldContain "${ConfigurationLimits.MAX_REMOTE_DEPTH} levels"
        }

        test("accepts exactly the most members and items and refuses one more") {
            layerOf(membersOf(ConfigurationLimits.MAX_REMOTE_KEYS))
            layerOf(objectOf("list" to JsonArray(List(ConfigurationLimits.MAX_REMOTE_KEYS - 1) { JsonNull })))

            val refusal = refusalOf(readingOf(membersOf(ConfigurationLimits.MAX_REMOTE_KEYS + 1)))
            refusal.code shouldBe ConfigurationViolationCodes.TOO_LARGE
            refusal.message shouldContain "${ConfigurationLimits.MAX_REMOTE_KEYS} members"
            val items = objectOf("list" to JsonArray(List(ConfigurationLimits.MAX_REMOTE_KEYS) { JsonNull }))
            refusalOf(readingOf(items)).code shouldBe ConfigurationViolationCodes.TOO_LARGE
        }

        test("accepts exactly the most bytes in UTF-8 and refuses one more") {
            val room = ConfigurationLimits.MAX_REMOTE_BYTES - bytesOf(KEY)
            val wide = "é".repeat(room / 2)
            layerOf(objectOf(KEY to JsonPrimitive("x".repeat(room))))
            layerOf(objectOf(KEY to JsonPrimitive(wide)))

            val refusal = refusalOf(readingOf(objectOf(KEY to JsonPrimitive("x".repeat(room + 1)))))
            refusal.code shouldBe ConfigurationViolationCodes.TOO_LARGE
            refusal.message shouldContain "${ConfigurationLimits.MAX_REMOTE_BYTES} bytes"
            refusalOf(readingOf(objectOf(KEY to JsonPrimitive(wide + "é")))).code shouldBe
                ConfigurationViolationCodes.TOO_LARGE
            val longKey = "x".repeat(ConfigurationLimits.MAX_REMOTE_BYTES + 1)
            refusalOf(readingOf(objectOf(longKey to JsonNull))).code shouldBe ConfigurationViolationCodes.TOO_LARGE
        }

        test("keeps a patch exactly when it lies within every limit, never truncating it") {
            checkAll(
                iterations = PROPERTY_ITERATIONS,
                genA = Arb.int(1..PAST_DEPTH),
                genB = Arb.int(0..PAST_KEYS),
                genC = Arb.element(UNITS),
                genD = Arb.int(0..PAST_BYTES),
            ) { depth, width, unit, length ->
                val shape = PatchShape(depth = depth, width = width, unit = unit, repeats = length / bytesOf(unit))
                val reading = readingOf(shape.element)

                reading.layers.isNotEmpty() shouldBe shape.isWithin
                reading.diagnostics.isEmpty() shouldBe shape.isWithin
                reading.layers.forEach { layer -> layer.content shouldNotBe null }
            }
        }

        test("never shows a key or value of a refused patch") {
            HostileFragments.all.forEach { fragment ->
                val marked = MARKER + fragment
                val patch = objectOf(marked to JsonPrimitive(marked.repeat(ConfigurationLimits.MAX_REMOTE_BYTES)))
                val refusal = refusalOf(readingOf(patch))

                isSafeToShow(refusal.toString()) shouldBe true
                refusal.toString() shouldNotContain MARKER
            }
        }
    }

    context("resolving with a remote layer") {
        test("sets values over the defaults and shows where they came from") {
            val patch = objectOf(
                HOST to JsonPrimitive(REMOTE_HOST),
                DATABASE to objectOf(POOL to JsonPrimitive(REMOTE_POOL)),
            )
            val resolved = resolvedOf(patch)

            resolved.value.host shouldBe REMOTE_HOST
            resolved.value.database.pool shouldBe REMOTE_POOL
            resolved.value.database.user shouldBe BASELINE.database.user
            resolved.origins.originOf(JsonPointer.of(HOST)) shouldBe ORIGIN
            resolved.origins.originOf(JsonPointer.of(DATABASE, POOL)) shouldBe ORIGIN
            resolved.origins.originOf(JsonPointer.of(DATABASE, "user")) shouldBe ConfigOrigin.Default
            resolved.origins.layerOf(JsonPointer.of(PORT)) shouldBe null
        }

        test("removes a value with null so that the value of the model shows again") {
            val resolved = resolvedOf(objectOf(HOST to JsonNull))

            resolved.value.host shouldBe Server().host
            resolved.origins.layerOf(JsonPointer.of(HOST)) shouldBe null
        }

        test("replaces a list as a whole, whatever its merge") {
            val defaults = BASELINE.copy(tags = listOf("a", "b"))
            val patch = layerOf(objectOf("tags" to JsonArray(listOf(JsonPrimitive("c")))))
            val resolution = SERVER.resolver { this.defaults = defaults }.resolve(listOf(patch))

            resolution.shouldBeInstanceOf<Resolution.Resolved<Server>>().value.tags shouldContainExactly listOf("c")
        }

        test("applies the patches in the order handed over") {
            val first = objectOf(HOST to JsonPrimitive("first"), PORT to JsonPrimitive(1))
            val second = objectOf(HOST to JsonPrimitive("second"))
            val resolved = resolvedOf(first, second)

            resolved.value.host shouldBe "second"
            resolved.value.port shouldBe 1
            resolved.origins.layerOf(JsonPointer.of(HOST)) shouldBe 1
            resolved.origins.layerOf(JsonPointer.of(PORT)) shouldBe 0
        }

        test("lets the environment and overrides win over a patch") {
            val environment = ConfigLayers.environment(SERVER, "APP", environmentOf(mapOf("APP_HOST" to "env")))
            val overrides = ConfigLayers.overrides(SERVER, mapOf(JsonPointer.of(PORT) to OVERRIDE_PORT.toString()))
            val remote = layerOf(objectOf(HOST to JsonPrimitive(REMOTE_HOST), PORT to JsonPrimitive(1)))
            val layers = buildList {
                addAll(environment.layers)
                addAll(overrides.layers)
                add(remote)
            }
            val resolved = resolutionOf(layers).shouldBeInstanceOf<Resolution.Resolved<Server>>()

            resolved.value.host shouldBe "env"
            resolved.value.port shouldBe OVERRIDE_PORT
            resolved.origins.originOf(JsonPointer.of(HOST)) shouldBe ConfigOrigin.Environment("APP_HOST")
        }

        test("rejects a patch that sets a secret, in plain text or as a reference") {
            listOf(SECRET_TEXT, $$"${env:SECRET_TEXT}").forEach { secret ->
                val patch = objectOf(DATABASE to objectOf("password" to JsonPrimitive(secret)))
                val rejected = rejectedOf(listOf(layerOf(patch)))

                val codes = rejected.diagnostics.map(ConfigDiagnostic::code)
                codes shouldContainExactly listOf(ConfigurationViolationCodes.REMOTE_SECRET)
                rejected.diagnostics.single().pointer shouldBe JsonPointer.of(DATABASE, "password")
                rejected.diagnostics.forEach { diagnostic -> diagnostic.toString() shouldNotContain secret }
            }
        }

        test("rejects a patch with a value of the wrong type, so that the caller keeps its last good value") {
            val rejected = rejectedOf(listOf(layerOf(objectOf(PORT to JsonPrimitive("high")))))

            rejected.diagnostics.map(ConfigDiagnostic::code) shouldContainExactly
                listOf(ConfigurationViolationCodes.TYPE)
        }

        test("merges a remote layer built at a pointer into the value there") {
            val content = yamlMapping { POOL to REMOTE_POOL }
            val layer = ConfigLayer(
                origin = ORIGIN,
                role = LayerRole.Remote,
                content = content,
                at = JsonPointer.of(DATABASE),
            )
            val scalar = ConfigLayer(
                origin = ORIGIN,
                role = LayerRole.Remote,
                content = yamlScalar(REMOTE_HOST),
                at = JsonPointer.of(HOST),
            )
            val resolved = resolutionOf(listOf(layer, scalar)).shouldBeInstanceOf<Resolution.Resolved<Server>>()

            resolved.value.database.pool shouldBe REMOTE_POOL
            resolved.value.host shouldBe REMOTE_HOST
            resolved.origins.layerOf(JsonPointer.of(DATABASE, POOL)) shouldBe 0
            resolved.origins.layerOf(JsonPointer.of(HOST)) shouldBe 1
        }

        test("sets a value where nothing lay before") {
            val layer = ConfigLayer(
                origin = ORIGIN,
                role = LayerRole.Remote,
                content = yamlScalar(REMOTE_HOST),
                at = JsonPointer.of(LABELS, TEAM),
            )
            val resolved = resolutionOf(listOf(layer)).shouldBeInstanceOf<Resolution.Resolved<Server>>()

            resolved.value.labels shouldBe mapOf(TEAM to REMOTE_HOST)
            resolved.origins.originOf(JsonPointer.of(LABELS, TEAM)) shouldBe ORIGIN
        }

        test("shows no remote origin for a member whose key is no text") {
            val content = yamlMapping { yamlMapping { KEY to 1 } to REMOTE_HOST }
            val layer = ConfigLayer(origin = ORIGIN, role = LayerRole.Remote, content = content)
            val resolution = resolutionOf(listOf(layer))

            resolution.origins.layers shouldContainExactly listOf(layer)
            resolution.origins.originOf(JsonPointer.of(HOST)) shouldBe ConfigOrigin.Default
        }

        test("refuses a remote layer that reaches no place or exceeds the limits of its definition") {
            val unreachable = ConfigLayer(
                origin = ORIGIN,
                role = LayerRole.Remote,
                content = yamlScalar(1),
                at = JsonPointer.of(PORT, "x"),
            )
            val deep = (1..TOO_DEEP_FOR_YAML).fold<Int, YamlNode>(yamlScalar(1)) { inner, _ ->
                yamlMapping { KEY to inner }
            }
            val tooDeep = ConfigLayer(origin = ORIGIN, role = LayerRole.Remote, content = deep)

            listOf(unreachable, tooDeep).forEach { layer ->
                val codes = rejectedOf(listOf(layer)).diagnostics.map(ConfigDiagnostic::code)
                codes shouldContainExactly listOf(ConfigurationViolationCodes.TOO_LARGE)
            }
        }
    }

    context("remote origins") {
        test("compare by their source and revision") {
            ORIGIN shouldBe ConfigOrigin.Remote(SOURCE, REVISION)
            ORIGIN.hashCode() shouldBe ConfigOrigin.Remote(SOURCE, REVISION).hashCode()
            ORIGIN shouldNotBe ConfigOrigin.Remote(SOURCE, REVISION + 1)
            ORIGIN shouldNotBe ConfigOrigin.Remote("configs/other", REVISION)
            ORIGIN shouldNotBe ConfigOrigin.Override
            ORIGIN.toString() shouldBe "Remote(\"configs/clients\", revision=7)"
        }

        test("escape a hostile source") {
            HostileFragments.all.forEach { fragment ->
                isSafeToShow(ConfigOrigin.Remote(fragment, REVISION).toString()) shouldBe true
            }
        }
    }
})
