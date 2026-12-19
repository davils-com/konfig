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

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.configuration
import com.davils.konfig.core.document.ConfigDocuments
import com.davils.konfig.core.document.DocumentParsing
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.Server
import com.davils.konfig.core.fixture.environmentOf
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.core.plan.planner
import com.davils.konfig.core.policy.OnUnknown
import com.davils.konfig.core.resolve.Resolution
import com.davils.konfig.core.resolve.resolver
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

private const val PORT: Int = 7

private const val POOL: Int = 9

private const val HOST_POLICY: String = "host: policy"

private const val HOST_USER: String = "host: user"

private const val PORT_USER: String = "port: $PORT"

private val POLICY: ConfigScope = ConfigScope("policy")

private val HOST: JsonPointer = JsonPointer.of("host")

private val DATABASE: JsonPointer = JsonPointer.of("database")

private val LENIENT: ConfigDefinition<Server> = configuration("server") { policies { onUnknown = OnUnknown.Keep } }

private fun textLayer(text: String, scope: ConfigScope, role: LayerRole): ConfigLayer {
    val origin = ConfigOrigin.Document(name = "$scope.yaml", scope = scope)
    val parsed = ConfigDocuments.parse(SERVER, origin, text).shouldBeInstanceOf<DocumentParsing.Parsed>()
    val document = parsed.document
    return ConfigLayer(origin = origin, role = role, content = document.content, document = document)
}

private fun userLayer(text: String): ConfigLayer = textLayer(text, ConfigScope.User, LayerRole.Root)

private fun policyLayer(text: String): ConfigLayer = textLayer(text, POLICY, LayerRole.Enforced)

private suspend fun resolved(
    vararg layers: ConfigLayer,
    definition: ConfigDefinition<Server> = SERVER,
): Resolution<Server> = definition.resolver().resolve(layers.toList())

private suspend fun valid(vararg layers: ConfigLayer): Resolution.Resolved<Server> =
    resolved(*layers).shouldBeInstanceOf<Resolution.Resolved<Server>>()

class EnforcedLayersTest : FunSpec({
    context("an enforced text") {
        test("wins over every text, the environment and the overrides, whatever the order is") {
            val environment = ConfigLayers.environment(SERVER, "APP", environmentOf(mapOf("APP_HOST" to "environment")))
            val overrides = ConfigLayers.overrides(SERVER, mapOf(HOST to "override"))
            val texts = listOf(policyLayer(HOST_POLICY), userLayer("$HOST_USER\n$PORT_USER"))
            val resolver = SERVER.resolver()
            val found = resolver.resolve(texts + environment.layers + overrides.layers)
            val resolution = found.shouldBeInstanceOf<Resolution.Resolved<Server>>()
            resolution.value.host shouldBe "policy"
            resolution.value.port shouldBe PORT
            resolution.origins.originOf(HOST) shouldBe ConfigOrigin.Document(name = "policy.yaml", scope = POLICY)
        }

        test("enforces only the keys it names, and a later one wins over an earlier one") {
            val resolution = valid(
                userLayer("database:\n  pool: 3"),
                policyLayer("host: first\ndatabase:\n  pool: $POOL"),
                policyLayer("host: second"),
            )
            resolution.value.host shouldBe "second"
            resolution.value.database.pool shouldBe POOL
            resolution.origins.isEnforced(HOST) shouldBe true
            resolution.origins.isEnforced(DATABASE) shouldBe false
            resolution.origins.isEnforced(DATABASE.child("pool")) shouldBe true
            resolution.origins.isEnforced(JsonPointer.of("port")) shouldBe false
        }

        test("without a value changes nothing") {
            val resolution = valid(userLayer(HOST_USER), policyLayer(""))
            resolution.value.host shouldBe "user"
            resolution.origins.isEnforced(JsonPointer.ROOT) shouldBe false
        }

        test("refuses a key the configuration does not know, also where the policies keep one") {
            val rejected = resolved(policyLayer("hots: policy"), definition = LENIENT)
                .shouldBeInstanceOf<Resolution.Rejected>()
            rejected.diagnostics.map { found -> found.code } shouldContainExactly
                listOf(ConfigurationViolationCodes.UNKNOWN)
            val _ = resolved(userLayer("hots: user"), definition = LENIENT)
                .shouldBeInstanceOf<Resolution.Resolved<Server>>()
        }

        test("refuses a value of another type") {
            val _ = resolved(policyLayer("port: none")).shouldBeInstanceOf<Resolution.Rejected>()
        }
    }

    context("a planner") {
        test("refuses a change of an enforced value and plans the others") {
            val resolution = valid(userLayer(PORT_USER), policyLayer(HOST_POLICY))
            val refused = SERVER.planner().update(
                resolution = resolution,
                target = ConfigScope.User,
                after = resolution.value.copy(host = "user", port = PORT + 1),
            )
            refused.isRejected shouldBe true
            val refusal = refused.diagnostics.single { found -> found.isError }
            refusal.code shouldBe ConfigurationViolationCodes.ENFORCED
            refusal.pointer shouldBe HOST
            val planned = SERVER.planner().update(
                resolution = resolution,
                target = ConfigScope.User,
                after = resolution.value.copy(port = PORT + 1),
            )
            planned.isRejected shouldBe false
            planned.writes.single().index shouldBe 0
        }

        test("refuses to reset an enforced value and never drops a value of an enforced text") {
            val resolution = valid(userLayer(HOST_USER), policyLayer(HOST_POLICY))
            SERVER.planner().reset(resolution.origins, ConfigScope.User, HOST).isRejected shouldBe true
            SERVER.planner().drop(resolution.origins, listOf(HOST)).writes shouldBe emptyList()
        }
    }
})
