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

import com.davils.knot.environment.Environment
import com.davils.kollect.core.MeterRegistry
import com.davils.konfetti.core.EventBus
import com.davils.konfig.store.history.HistoryPolicy
import com.davils.konfig.store.internal.MemoryStorage
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.kheck.Logger
import kotlinx.coroutines.CoroutineScope
import kotlin.time.Clock
import kotlin.time.Duration

/**
 * The declaration of a [ConfigStoreBuilder], validated before the store is created.
 *
 * @property secrets the resolvers of secret references.
 * @property history how the history is kept.
 * @since 1.0.0
 */
public class ConfigStoreConfiguration internal constructor(
    builder: ConfigStoreBuilder,
    public val secrets: SecretOptions,
    public val history: HistoryPolicy,
) : Validatable {
    /**
     * See [ConfigStoreBuilder.scope].
     *
     * @since 1.0.0
     */
    public val scope: CoroutineScope = builder.scope

    private val isStorageSet: Boolean = builder.storage != null

    /**
     * See [ConfigStoreBuilder.storage].
     *
     * @since 1.0.0
     */
    public val storage: ConfigStorage = builder.storage ?: MemoryStorage()

    /**
     * See [ConfigStoreBuilder.environment].
     *
     * @since 1.0.0
     */
    public val environment: Environment = builder.environment

    /**
     * See [ConfigStoreBuilder.events].
     *
     * @since 1.0.0
     */
    public val events: EventBus? = builder.events

    /**
     * See [ConfigStoreBuilder.meters].
     *
     * @since 1.0.0
     */
    public val meters: MeterRegistry? = builder.meters

    /**
     * See [ConfigStoreBuilder.logger].
     *
     * @since 2.0.0
     */
    public val logger: Logger = builder.logger

    /**
     * See [ConfigStoreBuilder.clock].
     *
     * @since 1.0.0
     */
    public val clock: Clock = builder.clock

    /**
     * See [ConfigStoreBuilder.lockTimeout].
     *
     * @since 1.0.0
     */
    public val lockTimeout: Duration = builder.lockTimeout

    /**
     * See [ConfigStoreBuilder.isWatching].
     *
     * @since 1.0.0
     */
    public val isWatching: Boolean = builder.isWatching

    /**
     * See [ConfigStoreBuilder.watchDebounce].
     *
     * @since 1.0.0
     */
    public val watchDebounce: Duration = builder.watchDebounce

    /**
     * See [ConfigStoreBuilder.changeBuffer].
     *
     * @since 1.0.0
     */
    public val changeBuffer: Int = builder.changeBuffer

    /**
     * See [ConfigStoreBuilder.maxResourceSize].
     *
     * @since 1.0.0
     */
    public val maxResourceSize: Long = builder.maxResourceSize

    internal val maxJournalLength: Int = builder.maxJournalLength

    internal val maxManifestLength: Int = builder.maxManifestLength

    override fun ValidationScope.validate() {
        if (!isStorageSet) fail(::storage, "must be set", StoreViolationCodes.INVALID_SETTING)
        val isTimely = lockTimeout.isPositive() && lockTimeout <= StoreLimits.MAX_LOCK_TIMEOUT
        if (!isTimely) {
            fail(
                ::lockTimeout,
                "must be positive and at most ${StoreLimits.MAX_LOCK_TIMEOUT}",
                StoreViolationCodes.INVALID_SETTING,
            )
        }
        if (watchDebounce.isNegative()) {
            fail(
                ::watchDebounce,
                "must not be negative",
                StoreViolationCodes.INVALID_SETTING,
            )
        }
        if (changeBuffer !in 1..StoreLimits.HARD_PENDING_CHANGES) {
            fail(
                ::changeBuffer,
                "must lie between 1 and ${StoreLimits.HARD_PENDING_CHANGES}",
                StoreViolationCodes.INVALID_LIMIT,
            )
        }
        if (maxResourceSize !in 1L..StoreLimits.HARD_RESOURCE_SIZE) {
            fail(
                ::maxResourceSize,
                "must lie between 1 and ${StoreLimits.HARD_RESOURCE_SIZE}",
                StoreViolationCodes.INVALID_LIMIT,
            )
        }
        if (maxJournalLength !in 1..StoreLimits.MAX_JOURNAL_LENGTH) {
            fail(
                ::maxJournalLength,
                "must lie between 1 and ${StoreLimits.MAX_JOURNAL_LENGTH}",
                StoreViolationCodes.INVALID_LIMIT,
            )
        }
        if (maxManifestLength !in 1..StoreLimits.MAX_MANIFEST_LENGTH) {
            fail(
                ::maxManifestLength,
                "must lie between 1 and ${StoreLimits.MAX_MANIFEST_LENGTH}",
                StoreViolationCodes.INVALID_LIMIT,
            )
        }
    }

    override fun toString(): String =
        "ConfigStoreConfiguration(storage=${storage.kind}, history=$history, secrets=$secrets, " +
            "lockTimeout=$lockTimeout, isWatching=$isWatching)"
}
