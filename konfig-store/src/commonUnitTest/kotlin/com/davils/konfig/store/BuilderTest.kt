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

package com.davils.konfig.store

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.core.secret.SecretResolution
import com.davils.konfig.core.secret.SecretResolver
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.optionsOf
import com.davils.konfig.store.storage.memoryStorage
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.core.validation.report.ValidationReport
import com.davils.kore.core.validation.violation.ViolationCode
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val EXTRA: String = "extra"

private const val SERVER_YAML: String = "server.yaml"
private const val SECRET: String = "hidden-override-value"

private fun resolverOf(name: String): SecretResolver = object : SecretResolver {
    override val scheme: String = name

    override suspend fun resolve(locator: String): SecretResolution = SecretResolution.Missing
}

private fun numbered(index: Int): String = "p$index"

private val SCOPE: CoroutineScope = CoroutineScope(Job())

private fun storeReport(block: ConfigStoreBuilder.() -> Unit): ValidationReport {
    val builder = ConfigStoreBuilder(SCOPE)
    builder.storage = memoryStorage()
    builder.block()
    return builder.validate()
}

private fun openingReport(block: OpeningBuilder.() -> Unit): ValidationReport {
    val builder = OpeningBuilder("server")
    builder.block()
    return builder.validate()
}

private val ValidationReport.codes: List<ViolationCode> get() = errors.map { violation -> violation.code }

private fun valid(report: ValidationReport) {
    report.isValid shouldBe true
}

private fun refused(report: ValidationReport, code: ViolationCode) {
    report.codes shouldContain code
}

class BuilderTest : FunSpec({
    context("the store") {
        test("needs a storage") {
            val builder = ConfigStoreBuilder(SCOPE)
            refused(builder.validate(), StoreViolationCodes.INVALID_SETTING)
            shouldThrow<ValidationException> { configStore(SCOPE) {} }
        }

        test("takes a lock timeout up to the most and not beyond") {
            valid(storeReport { lockTimeout = StoreLimits.MAX_LOCK_TIMEOUT })
            refused(
                storeReport { lockTimeout = StoreLimits.MAX_LOCK_TIMEOUT + 1.seconds },
                StoreViolationCodes.INVALID_SETTING,
            )
            refused(storeReport { lockTimeout = Duration.ZERO }, StoreViolationCodes.INVALID_SETTING)
        }

        test("takes no negative debounce") {
            valid(storeReport { watchDebounce = Duration.ZERO })
            refused(storeReport { watchDebounce = (-1).milliseconds }, StoreViolationCodes.INVALID_SETTING)
        }

        test("takes a change buffer up to the hard limit and not beyond") {
            valid(storeReport { changeBuffer = StoreLimits.HARD_PENDING_CHANGES })
            refused(
                storeReport { changeBuffer = StoreLimits.HARD_PENDING_CHANGES + 1 },
                StoreViolationCodes.INVALID_LIMIT,
            )
            refused(storeReport { changeBuffer = 0 }, StoreViolationCodes.INVALID_LIMIT)
        }

        test("takes a largest resource up to the hard limit and not beyond") {
            valid(storeReport { maxResourceSize = StoreLimits.HARD_RESOURCE_SIZE })
            refused(
                storeReport { maxResourceSize = StoreLimits.HARD_RESOURCE_SIZE + 1 },
                StoreViolationCodes.INVALID_LIMIT,
            )
            refused(storeReport { maxResourceSize = 0L }, StoreViolationCodes.INVALID_LIMIT)
        }

        test("takes as many resolvers as allowed, one per scheme, with a timeout within its range") {
            val most = (1..ConfigurationLimits.MAX_SECRET_RESOLVERS).map { index -> resolverOf("s$index") }
            valid(storeReport { secrets { most.forEach(::resolver) } })
            refused(
                storeReport { secrets { (most + resolverOf(EXTRA)).forEach(::resolver) } },
                StoreViolationCodes.TOO_MANY,
            )
            refused(
                storeReport { secrets { listOf(resolverOf("a"), resolverOf("a")).forEach(::resolver) } },
                StoreViolationCodes.INVALID_SETTING,
            )
            valid(storeReport { secrets { timeout = ConfigurationLimits.MAX_SECRET_TIMEOUT } })
            refused(
                storeReport { secrets { timeout = ConfigurationLimits.MAX_SECRET_TIMEOUT + 1.seconds } },
                StoreViolationCodes.INVALID_SETTING,
            )
        }

        test("takes limits of the journal and the manifest up to their most and not beyond") {
            valid(
                storeReport {
                    maxJournalLength = StoreLimits.MAX_JOURNAL_LENGTH
                    maxManifestLength = StoreLimits.MAX_MANIFEST_LENGTH
                },
            )
            refused(
                storeReport { maxJournalLength = StoreLimits.MAX_JOURNAL_LENGTH + 1 },
                StoreViolationCodes.INVALID_LIMIT,
            )
            refused(storeReport { maxJournalLength = 0 }, StoreViolationCodes.INVALID_LIMIT)
            refused(
                storeReport { maxManifestLength = StoreLimits.MAX_MANIFEST_LENGTH + 1 },
                StoreViolationCodes.INVALID_LIMIT,
            )
            refused(storeReport { maxManifestLength = 0 }, StoreViolationCodes.INVALID_LIMIT)
        }

        test("takes a history within its limits") {
            valid(
                storeReport {
                    history {
                        maxEntries = StoreLimits.HARD_HISTORY_ENTRIES
                        maxSize = StoreLimits.HARD_HISTORY_SIZE
                    }
                },
            )
            refused(
                storeReport { history { maxEntries = StoreLimits.HARD_HISTORY_ENTRIES + 1 } },
                StoreViolationCodes.INVALID_LIMIT,
            )
            refused(storeReport { history { maxEntries = 0 } }, StoreViolationCodes.INVALID_LIMIT)
            refused(
                storeReport { history { maxSize = StoreLimits.HARD_HISTORY_SIZE + 1 } },
                StoreViolationCodes.INVALID_LIMIT,
            )
            refused(storeReport { history { maxAge = Duration.ZERO } }, StoreViolationCodes.INVALID_SETTING)
            refused(storeReport { history { grace = (-1).seconds } }, StoreViolationCodes.INVALID_SETTING)
        }

        test("describes itself without secrets") {
            val builder = ConfigStoreBuilder(SCOPE)
            builder.storage = memoryStorage()
            val configuration = builder.build()
            configuration.toString() shouldContain "storage=memory"
            configuration.history.toString() shouldContain "maxEntries=${StoreLimits.MAX_HISTORY_ENTRIES}"
            configuration.secrets.toString() shouldContain "resolvers=0"
            configuration.history shouldBe configuration.history
        }
    }

    context("an opening") {
        test("declares as many scopes as allowed, each once") {
            val scopes = (1..StoreLimits.MAX_SCOPES).map { index -> ConfigScope("s$index") }
            valid(openingReport { scopes.forEach { scope -> scope(scope, "${scope.name}.yaml") } })
            refused(
                openingReport {
                    (
                        scopes +
                            ConfigScope(
                                EXTRA,
                            )
                        ).forEach { scope -> scope(scope, "${scope.name}.yaml") }
                },
                StoreViolationCodes.TOO_MANY,
            )
            refused(
                openingReport {
                    scope(ConfigScope.User, "a.yaml")
                    scope(ConfigScope.User, "b.yaml")
                },
                StoreViolationCodes.INVALID_SCOPE,
            )
        }

        test("writes only to a declared scope that is not read-only") {
            refused(openingReport { writeTo = ConfigScope.System }, StoreViolationCodes.INVALID_SCOPE)
            refused(
                openingReport {
                    scope(ConfigScope.System, SERVER_YAML) { isReadOnly = true }
                    writeTo = ConfigScope.System
                },
                StoreViolationCodes.INVALID_SCOPE,
            )
            val options = optionsOf { scope(ConfigScope.User, SERVER_YAML) { isReadOnly = true } }
            options.writeTo shouldBe null
        }

        test("checks the resource and the place of a scope") {
            refused(openingReport { scope(ConfigScope.User, "../server.yaml") }, StoreViolationCodes.INVALID_RESOURCE)
            val long = JsonPointer.of("p".repeat(POINTER_LENGTH + 1))
            refused(
                openingReport { scope(ConfigScope.User, SERVER_YAML) { at = long } },
                StoreViolationCodes.INVALID_POINTER,
            )
        }

        test("activates as many distinct kebab profiles as allowed") {
            val profiles = (1..StoreLimits.MAX_PROFILES).map { index -> numbered(index) }
            valid(openingReport { profiles.forEach { profile -> profiles(profile) } })
            refused(
                openingReport { (profiles + EXTRA).forEach { profile -> profiles(profile) } },
                StoreViolationCodes.TOO_MANY,
            )
            refused(openingReport { profiles("Local") }, StoreViolationCodes.INVALID_PROFILE)
            refused(openingReport { profiles("local", "local") }, StoreViolationCodes.INVALID_PROFILE)
        }

        test("takes as many overrides as allowed and never shows their values") {
            valid(
                openingReport {
                    repeat(
                        ConfigurationLimits.MAX_OVERRIDES,
                    ) { index -> override(JsonPointer.of(numbered(index)), "1") }
                },
            )
            refused(
                openingReport {
                    repeat(
                        ConfigurationLimits.MAX_OVERRIDES + 1,
                    ) { index -> override(JsonPointer.of(numbered(index)), "1") }
                },
                StoreViolationCodes.TOO_MANY,
            )
            val options = optionsOf { override(JsonPointer.of("password"), SECRET) }
            options.toString() shouldNotContain SECRET
        }

        test("checks the prefix, the schemes of includes and the coalescing") {
            refused(openingReport { environmentPrefix = "app" }, StoreViolationCodes.INVALID_PREFIX)
            valid(openingReport { environmentPrefix = "APP" })
            refused(openingReport { allowInclude("not a scheme") }, StoreViolationCodes.INVALID_SETTING)
            refused(openingReport { coalescing { debounce = Duration.ZERO } }, StoreViolationCodes.INVALID_SETTING)
            refused(
                openingReport {
                    coalescing {
                        debounce = 2.seconds
                        maxDelay = 1.seconds
                    }
                },
                StoreViolationCodes.INVALID_SETTING,
            )
            val coalescing = optionsOf { coalescing() }.coalescing
            coalescing.shouldNotBeNull().toString() shouldContain "debounce"
            coalescing shouldBe coalescing
        }

        test("is refused by the store before anything is read") {
            val store = configStore(SCOPE) { storage = memoryStorage() }
            shouldThrow<ValidationException> { store.open(SERVER) { profiles("Bad") } }
        }
    }
})

private const val POINTER_LENGTH: Int = 1_024
