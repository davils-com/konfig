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
import com.davils.konfig.store.history.HistoryBuilder
import com.davils.konfig.store.history.HistoryPolicy
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlinx.coroutines.CoroutineScope
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private val DEFAULT_WATCH_DEBOUNCE: Duration = 100.milliseconds

/**
 * Declares a [ConfigStore]: its storage, the environment of its overrides, its secrets, its history and its
 * telemetry.
 *
 * A builder is used once, inside [configStore], and is not safe to share between threads.
 *
 * @property scope the scope whose children watch the storage and write coalesced changes. The store never chooses a
 * dispatcher of its own and ends its work when the scope ends or when it is closed.
 * @since 1.0.0
 */
@DavilsDsl
public class ConfigStoreBuilder internal constructor(public val scope: CoroutineScope) :
    ValidatingBuilder<ConfigStoreConfiguration>() {
    private var secrets: SecretOptions? = null
    private var history: HistoryPolicy? = null

    /**
     * Where the store keeps its texts and its state, such as `fileStorage(fileSystem, root, state)`; required.
     *
     * @since 1.0.0
     */
    public var storage: ConfigStorage? = null

    /**
     * The environment the overrides of a configuration with an `environmentPrefix` are read from;
     * [Environment.SYSTEM] by default.
     *
     * @since 1.0.0
     */
    public var environment: Environment = Environment.SYSTEM

    /**
     * The event bus that receives the [ConfigEvent]s on the topic `konfig`, or `null` for none.
     *
     * @since 1.0.0
     */
    public var events: EventBus? = null

    /**
     * The registry of the meters `konfig.*`, or `null` for none.
     *
     * @since 1.0.0
     */
    public var meters: MeterRegistry? = null

    /**
     * The clock of the snapshots and of the names of quarantined resources; [Clock.System] by default.
     *
     * @since 1.0.0
     */
    public var clock: Clock = Clock.System

    /**
     * How long the store waits for a lock of its storage, positive and at most [StoreLimits.MAX_LOCK_TIMEOUT];
     * [StoreLimits.DEFAULT_LOCK_TIMEOUT] by default. A lock not granted in time fails the write.
     *
     * @since 1.0.0
     */
    public var lockTimeout: Duration = StoreLimits.DEFAULT_LOCK_TIMEOUT

    /**
     * Whether open configurations follow the changes of their storage; `true` by default.
     *
     * @since 1.0.0
     */
    public var isWatching: Boolean = true

    /**
     * How long a configuration waits after a change of its storage for further changes before it reloads, not
     * negative; 100 milliseconds by default.
     *
     * @since 1.0.0
     */
    public var watchDebounce: Duration = DEFAULT_WATCH_DEBOUNCE

    /**
     * How many changes wait for one collector of [Config.changes] before it receives [ConfigUpdate.Resynchronized]
     * instead, from 1 to [StoreLimits.HARD_PENDING_CHANGES]; [StoreLimits.MAX_PENDING_CHANGES] by default.
     *
     * @since 1.0.0
     */
    public var changeBuffer: Int = StoreLimits.MAX_PENDING_CHANGES

    /**
     * The largest resource in bytes the store reads, from 1 to [StoreLimits.HARD_RESOURCE_SIZE];
     * [StoreLimits.MAX_RESOURCE_SIZE] by default. A larger one is refused before it is read.
     *
     * @since 1.0.0
     */
    public var maxResourceSize: Long = StoreLimits.MAX_RESOURCE_SIZE

    internal var maxJournalLength: Int = StoreLimits.MAX_JOURNAL_LENGTH

    internal var maxManifestLength: Int = StoreLimits.MAX_MANIFEST_LENGTH

    override val subject: String get() = "configuration store"

    /**
     * Declares the resolvers of secret references.
     *
     * @param block the declaration.
     * @since 1.0.0
     */
    public fun secrets(block: SecretsBuilder.() -> Unit) {
        secrets = nested(SecretsBuilder(), ::secrets, block)
    }

    /**
     * Declares how the history is kept.
     *
     * @param block the declaration.
     * @since 1.0.0
     */
    public fun history(block: HistoryBuilder.() -> Unit) {
        history = nested(HistoryBuilder(), ::history, block)
    }

    override fun assemble(): ConfigStoreConfiguration = ConfigStoreConfiguration(
        builder = this,
        secrets = secrets ?: SecretsBuilder().build(),
        history = history ?: HistoryPolicy.Default,
    )
}
