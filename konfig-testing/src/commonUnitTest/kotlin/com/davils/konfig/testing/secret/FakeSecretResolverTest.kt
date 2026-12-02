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

package com.davils.konfig.testing.secret

import com.davils.konfig.core.secret.Secret
import com.davils.konfig.core.secret.SecretResolution
import com.davils.konfig.testing.TestingLimits
import com.davils.konfig.testing.TestingViolationCodes
import com.davils.kore.core.validation.report.ValidationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val VAULT: String = "vault"
private const val DB: String = "db"
private const val VALUE: String = "s3cret"
private const val PLAIN: String = "plain"
private const val GONE: String = "gone"
private const val BROKEN: String = "broken"
private const val ANSWERED: Int = 5

private fun codesOf(exception: ValidationException) = exception.report.violations.map { violation -> violation.code }

class FakeSecretResolverTest : FunSpec({
    coroutineTestScope = true

    context("a fake secret resolver") {
        test("answers what it declares and misses the rest") {
            val resolver = fakeSecretResolver(VAULT) {
                secret(locator = DB, value = VALUE, lease = 1.minutes)
                secret(locator = PLAIN, value = VALUE)
                missing(GONE)
                failing(BROKEN)
            }
            resolver.scheme shouldBe VAULT
            resolver.resolve(DB) shouldBe SecretResolution.Resolved(Secret(VALUE), 1.minutes)
            resolver.resolve(PLAIN) shouldBe SecretResolution.Resolved(Secret(VALUE))
            resolver.resolve(GONE) shouldBe SecretResolution.Missing
            resolver.resolve(BROKEN) shouldBe SecretResolution.Failed
            resolver.resolve("undeclared") shouldBe SecretResolution.Missing
            resolver.requests shouldBe listOf(DB, PLAIN, GONE, BROKEN, "undeclared")
            resolver.requestCount shouldBe ANSWERED
        }

        test("throws for a throwing locator") {
            val resolver = fakeSecretResolver(VAULT) { throwing(DB) }
            shouldThrow<IllegalStateException> { resolver.resolve(DB) }
        }

        test("answers a slow locator after its delay") {
            val resolver = fakeSecretResolver(VAULT) {
                slow(DB, delay = 10.seconds, value = VALUE)
                slow("never", delay = Duration.INFINITE)
            }
            resolver.resolve(DB) shouldBe SecretResolution.Resolved(Secret(VALUE))
            withTimeoutOrNull(1.minutes) { resolver.resolve("never") } shouldBe null
            fakeSecretResolver(VAULT) { slow(DB, delay = 1.seconds) }.resolve(DB) shouldBe SecretResolution.Missing
        }

        test("records as many requests as allowed and counts every one") {
            val resolver = fakeSecretResolver(VAULT)
            repeat(TestingLimits.MAX_RECORDED_REQUESTS + 1) { resolver.resolve(DB) }
            resolver.requests.size shouldBe TestingLimits.MAX_RECORDED_REQUESTS
            resolver.requestCount shouldBe TestingLimits.MAX_RECORDED_REQUESTS + 1
        }

        test("shows no value") {
            val resolver = fakeSecretResolver(VAULT) { secret(locator = DB, value = VALUE) }
            resolver.toString() shouldNotContain VALUE
            resolver.toString() shouldBe "FakeSecretResolver(vault, secrets=1, requests=0)"
        }
    }

    context("the declarations of a fake secret resolver") {
        test("refuse an invalid scheme, repeated or invalid locators and invalid durations") {
            val refusal = shouldThrow<ValidationException> {
                fakeSecretResolver("Vault") {
                    secret(locator = DB, value = VALUE)
                    missing(DB)
                    failing("")
                    secret(locator = "lease", value = VALUE, lease = Duration.ZERO)
                }
            }
            codesOf(refusal) shouldBe listOf(
                TestingViolationCodes.INVALID_SECRET,
                TestingViolationCodes.DUPLICATE_SECRET,
                TestingViolationCodes.INVALID_SECRET,
                TestingViolationCodes.INVALID_SECRET,
            )
            shouldThrow<ValidationException> { fakeSecretResolver(VAULT) { slow(DB, delay = (-1).seconds) } }
            shouldThrow<ValidationException> { fakeSecretResolver(VAULT) { missing("a}b") } }
            shouldThrow<ValidationException> { fakeSecretResolver(VAULT) { missing("x".repeat(LONG)) } }
        }

        test("keep as many locators as allowed and report one more") {
            fakeSecretResolver(VAULT) {
                repeat(TestingLimits.MAX_FAKE_SECRETS) { index -> missing("l$index") }
            }.toString() shouldBe "FakeSecretResolver(vault, secrets=${TestingLimits.MAX_FAKE_SECRETS}, requests=0)"
            val refusal = shouldThrow<ValidationException> {
                fakeSecretResolver(VAULT) { repeat(TestingLimits.MAX_FAKE_SECRETS + 1) { index -> missing("l$index") } }
            }
            codesOf(refusal) shouldContain TestingViolationCodes.TOO_MANY
        }
    }
})

private const val LONG: Int = 513
