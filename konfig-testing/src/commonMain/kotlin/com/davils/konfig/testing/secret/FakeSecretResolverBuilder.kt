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

import com.davils.konfig.testing.TestingLimits
import com.davils.konfig.testing.internal.FakeAnswer
import com.davils.konfig.testing.internal.FakeSecret
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration

/**
 * Declares what a [FakeSecretResolver] answers for each locator; a locator it does not declare is
 * [com.davils.konfig.core.secret.SecretResolution.Missing].
 *
 * At most [TestingLimits.MAX_FAKE_SECRETS] locators are kept; a builder that declares more reports it once. Every
 * locator may be declared once.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class FakeSecretResolverBuilder internal constructor(private val scheme: String) :
    ValidatingBuilder<FakeSecretResolver>() {
    private val secrets: MutableList<FakeSecret> = mutableListOf()
    private var isOverflowing: Boolean = false

    override val subject: String get() = "fake secret resolver"

    /**
     * Answers [locator] with [value].
     *
     * @param locator the locator, such as `db` for the reference `${'$'}{vault:db}`.
     * @param value the value of the secret.
     * @param lease how long the secret is valid, or `null` for no lease; must be positive.
     * @since 1.0.0
     */
    public fun secret(locator: String, value: String, lease: Duration? = null) {
        declare(FakeSecret(locator, FakeAnswer.Resolved(value, lease)))
    }

    /**
     * Answers [locator] with [com.davils.konfig.core.secret.SecretResolution.Missing].
     *
     * @param locator the locator.
     * @since 1.0.0
     */
    public fun missing(locator: String) {
        declare(FakeSecret(locator, FakeAnswer.Missing))
    }

    /**
     * Answers [locator] with [com.davils.konfig.core.secret.SecretResolution.Failed].
     *
     * @param locator the locator.
     * @since 1.0.0
     */
    public fun failing(locator: String) {
        declare(FakeSecret(locator, FakeAnswer.Failed))
    }

    /**
     * Throws an [IllegalStateException] for [locator], as a broken resolver would; a resolution contains it.
     *
     * @param locator the locator.
     * @since 1.0.0
     */
    public fun throwing(locator: String) {
        declare(FakeSecret(locator, FakeAnswer.Throwing))
    }

    /**
     * Answers [locator] after [delay], with [value] or, if it is `null`,
     * [com.davils.konfig.core.secret.SecretResolution.Missing]; a delay beyond the timeout of a
     * resolution lets it time out. The delay runs on the clock of the caller, so under a test scheduler it is virtual.
     *
     * @param locator the locator.
     * @param delay how long to wait; must not be negative, and [Duration.INFINITE] waits until cancelled.
     * @param value the value of the secret, or `null`.
     * @since 1.0.0
     */
    public fun slow(locator: String, delay: Duration, value: String? = null) {
        val answer = value?.let { found -> FakeAnswer.Resolved(found, lease = null) } ?: FakeAnswer.Missing
        declare(FakeSecret(locator, answer, delay))
    }

    override fun assemble(): FakeSecretResolver = FakeSecretResolver(
        scheme = scheme,
        secrets = secrets,
        isOverflowing = isOverflowing,
    )

    private fun declare(secret: FakeSecret) {
        checkOpen()
        if (secrets.size >= TestingLimits.MAX_FAKE_SECRETS) {
            isOverflowing = true
            return
        }
        secrets += secret
    }
}
