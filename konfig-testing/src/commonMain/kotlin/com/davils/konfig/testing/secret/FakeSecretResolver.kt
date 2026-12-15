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

@file:OptIn(DavilsInternal::class)

package com.davils.konfig.testing.secret

import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.secret.Secret
import com.davils.konfig.core.secret.SecretResolution
import com.davils.konfig.core.secret.SecretResolver
import com.davils.konfig.testing.TestingLimits
import com.davils.konfig.testing.TestingViolationCodes
import com.davils.konfig.testing.internal.FakeAnswer
import com.davils.konfig.testing.internal.FakeSecret
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.concurrency.Guard
import com.davils.kore.core.concurrency.guard
import com.davils.kore.core.naming.NameRule
import com.davils.kore.core.naming.nameRule
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlinx.coroutines.delay

private const val CLOSE: Char = '}'

private val SCHEME: NameRule = nameRule {
    maxLength = ConfigurationLimits.MAX_NAME_LENGTH
    example = "vault"
}

/**
 * A [SecretResolver] that answers what its [FakeSecretResolverBuilder] declared, created by [fakeSecretResolver].
 *
 * It records the locators it is asked for, at most [TestingLimits.MAX_RECORDED_REQUESTS], and counts every request.
 * It is safe to use from several coroutines at once. Its `toString` shows the scheme and counts, never a value.
 *
 * @property scheme the scheme it resolves.
 * @since 1.0.0
 */
public class FakeSecretResolver internal constructor(
    override val scheme: String,
    secrets: List<FakeSecret>,
    private val isOverflowing: Boolean,
) : SecretResolver, Validatable {
    private val secrets: List<FakeSecret> = secrets.immutableList()
    private val byLocator: Map<String, FakeSecret> = this.secrets.associateBy(FakeSecret::locator)
    private val guard: Guard = guard()
    private val recorded: MutableList<String> = mutableListOf()
    private var counted: Int = 0

    /**
     * The locators asked for, in order, at most [TestingLimits.MAX_RECORDED_REQUESTS].
     *
     * @since 1.0.0
     */
    public val requests: List<String> get() = guard.locked { recorded.toList() }.immutableList()

    /**
     * How many times a locator was asked for.
     *
     * @since 1.0.0
     */
    public val requestCount: Int get() = guard.locked { counted }

    /**
     * Answers [locator] as declared, after the declared delay.
     *
     * @param locator the locator.
     * @return the declared answer, or [SecretResolution.Missing] for an undeclared locator.
     * @throws IllegalStateException if [locator] was declared with [FakeSecretResolverBuilder.throwing].
     * @since 1.0.0
     */
    override suspend fun resolve(locator: String): SecretResolution {
        guard.locked {
            counted += 1
            if (recorded.size < TestingLimits.MAX_RECORDED_REQUESTS) recorded += locator
        }
        val secret = byLocator[locator] ?: return SecretResolution.Missing
        if (secret.delay.isPositive()) delay(secret.delay)
        return answerOf(secret.answer)
    }

    private fun answerOf(answer: FakeAnswer): SecretResolution = when (answer) {
        is FakeAnswer.Resolved -> SecretResolution.Resolved(Secret(answer.value), answer.lease)
        FakeAnswer.Missing -> SecretResolution.Missing
        FakeAnswer.Failed -> SecretResolution.Failed
        FakeAnswer.Throwing -> error("The fake secret resolver failed on purpose")
    }

    override fun ValidationScope.validate() {
        if (!SCHEME.matches(scheme)) {
            fail(::scheme, "must be a lower-case kebab name such as vault", TestingViolationCodes.INVALID_SECRET)
        }
        if (isOverflowing) {
            fail("may declare at most ${TestingLimits.MAX_FAKE_SECRETS} locators", TestingViolationCodes.TOO_MANY)
        }
        validateSecrets()
    }

    private fun ValidationScope.validateSecrets() {
        val locators = secrets.map(FakeSecret::locator)
        if (locators.distinct().size != locators.size) {
            fail("must declare every locator once", TestingViolationCodes.DUPLICATE_SECRET)
        }
        if (!locators.all(::isLocator)) {
            val message = "must declare non-empty locators of at most ${ConfigurationLimits.MAX_REFERENCE_LENGTH} " +
                "characters without a closing brace"
            fail(message, TestingViolationCodes.INVALID_SECRET)
        }
        if (!secrets.all(::isTimely)) {
            fail("must declare delays that are not negative and positive leases", TestingViolationCodes.INVALID_SECRET)
        }
    }

    private fun isLocator(locator: String): Boolean =
        locator.isNotEmpty() && locator.length <= ConfigurationLimits.MAX_REFERENCE_LENGTH && CLOSE !in locator

    private fun isTimely(secret: FakeSecret): Boolean {
        val lease = when (val answer = secret.answer) {
            is FakeAnswer.Resolved -> answer.lease
            is FakeAnswer.Missing, is FakeAnswer.Failed, is FakeAnswer.Throwing -> null
        }
        val isLeased = lease == null || lease.isPositive()
        return isLeased && !secret.delay.isNegative()
    }

    override fun toString(): String = "FakeSecretResolver($scheme, secrets=${secrets.size}, requests=$requestCount)"
}
