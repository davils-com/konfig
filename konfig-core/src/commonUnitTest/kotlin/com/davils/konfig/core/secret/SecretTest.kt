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

package com.davils.konfig.core.secret

import com.davils.kaml.serialization.yamlFormat
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.fixture.Route
import com.davils.konfig.core.fixture.environmentOf
import com.davils.konfig.core.fixture.linesOf
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val VALUE: String = "hunter2"
private const val VARIABLE: String = "DB_PASSWORD"
private const val MASK: String = "****"

class SecretTest : FunSpec({
    context("a secret") {
        test("shows its value only when revealed") {
            val secret = Secret(VALUE)

            secret.reveal() shouldBe VALUE
            secret.toString() shouldBe MASK
            secret shouldBe Secret(VALUE)
            secret shouldNotBe Secret("other")
            secret.hashCode() shouldBe Secret(VALUE).hashCode()
        }

        test("is masked by every encoding of a model and read back from its text") {
            val format = yamlFormat()
            val route = Route(name = "r", token = Secret(VALUE))

            val text = format.encodeToString(Route.serializer(), route)

            text shouldNotContain VALUE
            text shouldBe linesOf("name: r", "target: /", "token: \"$MASK\"")
            format.decodeFromString(Route.serializer(), "name: r\ntoken: $VALUE\n").token shouldBe Secret(VALUE)
        }
    }

    context("a reference") {
        test("reads a scheme and a locator and writes them back") {
            val written = $$"${env:$$VARIABLE}"
            val reference = SecretReference.parseOrNull(written).shouldNotBeNull()

            reference shouldBe SecretReference(scheme = "env", locator = VARIABLE)
            reference.text shouldBe written
            reference.toString() shouldBe written
            reference.hashCode() shouldBe SecretReference(scheme = "env", locator = VARIABLE).hashCode()
            SecretReference.parseOrNull($$"${env:a:b}")?.locator shouldBe "a:b"
        }

        test("is refused for malformed text") {
            val texts = listOf(
                "",
                "env:X",
                $$"${env:X",
                $$"${:X}",
                $$"${env:}",
                $$"${Env:X}",
                $$"${env}",
                $$"${env:a}b}",
                $$"${env:" + "x".repeat(ConfigurationLimits.MAX_REFERENCE_LENGTH) + "}",
            )

            texts.forEach { text -> SecretReference.parseOrNull(text).shouldBeNull() }
            shouldThrow<IllegalArgumentException> { SecretReference(scheme = "Env", locator = VARIABLE) }
            shouldThrow<IllegalArgumentException> { SecretReference(scheme = "env", locator = "") }
        }

        test("never fails on any text and reads back what it wrote") {
            checkAll(Arb.string(maxSize = 64)) { text ->
                val reference = SecretReference.parseOrNull(text)

                reference?.let { found -> SecretReference.parseOrNull(found.text) shouldBe found }
            }
        }
    }

    context("resolution") {
        test("the environment resolver reads the variable a reference names") {
            val resolver = environmentSecrets(environmentOf(mapOf(VARIABLE to VALUE)))

            val found = resolver.resolve(VARIABLE)

            found.shouldBeInstanceOf<SecretResolution.Resolved>().secret.reveal() shouldBe VALUE
            found.toString() shouldBe "Resolved(lease=none)"
            resolver.resolve("MISSING") shouldBe SecretResolution.Missing
            resolver.scheme shouldBe ENVIRONMENT_SCHEME
            resolver.toString() shouldBe "EnvironmentSecretResolver"
        }

        test("a resolved secret needs a positive lease") {
            val leased = SecretResolution.Resolved(Secret(VALUE), 1.seconds)

            leased shouldBe SecretResolution.Resolved(Secret(VALUE), 1.seconds)
            leased.hashCode() shouldBe SecretResolution.Resolved(Secret(VALUE), 1.seconds).hashCode()
            leased.toString() shouldNotContain VALUE
            shouldThrow<IllegalArgumentException> { SecretResolution.Resolved(Secret(VALUE), Duration.ZERO) }
            SecretResolution.Missing.toString() shouldBe "Missing"
            SecretResolution.Failed.toString() shouldBe "Failed"
        }
    }

    context("bounds") {
        test("refuse a locator with a closing brace or beyond the longest reference, and read the system by default") {
            shouldThrow<IllegalArgumentException> { SecretReference(scheme = "env", locator = "a}b") }
            shouldThrow<IllegalArgumentException> {
                SecretReference(scheme = "env", locator = "x".repeat(ConfigurationLimits.MAX_REFERENCE_LENGTH))
            }
            environmentSecrets().scheme shouldBe ENVIRONMENT_SCHEME
        }
    }
})
