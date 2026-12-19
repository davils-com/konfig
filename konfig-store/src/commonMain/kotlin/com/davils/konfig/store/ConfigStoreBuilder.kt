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

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.path.Path
import com.davils.katalog.web.WebStorageArea
import com.davils.katalog.web.webStorage
import com.davils.knot.environment.Environment
import com.davils.kollect.core.MeterRegistry
import com.davils.konfetti.core.EventBus
import com.davils.konfig.store.history.HistoryBuilder
import com.davils.konfig.store.history.HistoryPolicy
import com.davils.konfig.store.internal.DEFAULT_CONFIG_ROOT
import com.davils.konfig.store.internal.DEFAULT_STATE_ROOT
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.fileStorage
import com.davils.konfig.store.storage.keyValueStorage
import com.davils.konfig.store.storage.webStorageValues
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.kheck.Logger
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
     * Where the store keeps its texts and its state; required. [inFiles], [inLocalStorage] and, on the JVM and
     * Kotlin/Native, `onDisk` set it for the common places, and any [ConfigStorage] can be set directly.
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
     * The logger the store writes to, usually one the application takes from its kheck engine; [Logger.None], which
     * writes nothing, by default.
     *
     * The store makes its child logger `store` once, when it is built, and writes one record for every [ConfigEvent],
     * whether or not an event bus is set: an opening, a write, a reload, a recovery, a quarantine, a restore and a
     * close, each with a constant message and the id of the definition, the kind of the storage and the names, numbers,
     * causes and outcomes of its event as fields. A record never holds a value, a text or a secret of a configuration.
     * Failures, a quarantine and a recovery are written at `Warn` or `Error`, successful openings, writes, reloads and
     * restores at `Info` and a close at `Debug`.
     *
     * The store calls the logger on the coroutine that caused the event, never under a lock of its own. A logger that
     * throws, even a cancellation, is contained and counted in the gauge `konfig.logging_failures` of [meters]; it
     * never changes what the store does. As everywhere Kore's `isolated` contains foreign code, a fatal error of the
     * logger is passed on, and a logger that blocks blocks the coroutine that writes.
     *
     * @since 2.0.0
     */
    public var logger: Logger = Logger.None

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
     * Keeps the configurations on [fileSystem], a file system of Katalog the application created and closes itself:
     * the texts below [root], such as `config://server.yaml`, and the journals, histories and locks of the store below
     * [state]. The defaults fit a file system that mounts the storage directories of the operating system, as
     * `storage(directories)` of katalog-local does.
     *
     * @param fileSystem the file system.
     * @param root where the texts lie; `config://` by default.
     * @param state where the store keeps its own records; `state://konfig/` by default.
     * @since 1.0.0
     */
    public fun inFiles(fileSystem: FileSystem, root: Path = DEFAULT_CONFIG_ROOT, state: Path = DEFAULT_STATE_ROOT) {
        storage = fileStorage(fileSystem = fileSystem, root = root, state = state)
    }

    /**
     * Keeps the configurations on [fileSystem] like the other `inFiles` and also follows the changes of the directories
     * [shared], the places of the scopes whose resources are named with a scheme, such as the directory an
     * administrator keeps defaults and enforced values in.
     *
     * @param fileSystem the file system.
     * @param shared the further directories that are watched, such as `system://`.
     * @param root where the texts lie; `config://` by default.
     * @param state where the store keeps its own records; `state://konfig/` by default.
     * @since 2.1.0
     */
    public fun inFiles(
        fileSystem: FileSystem,
        shared: List<Path>,
        root: Path = DEFAULT_CONFIG_ROOT,
        state: Path = DEFAULT_STATE_ROOT,
    ) {
        storage = fileStorage(fileSystem = fileSystem, root = root, state = state, shared = shared)
    }

    /**
     * Keeps the configurations in the local storage of the browser, one key per value below [prefix], such as
     * `inventory:config:server:…`, written atomically under a Web Lock and followed in other tabs.
     *
     * Web Storage exists only in a browser and in its workers; elsewhere, on the JVM and under Node.js, every open of
     * a configuration fails with [com.davils.konfig.store.storage.StorageFailure.Unavailable]. Every script of the
     * origin reads the local storage, so a configuration with secrets does not belong there.
     *
     * @param prefix the prefix of every key, such as `inventory:`, as the prefix of a Web Storage area of Katalog
     * accepts it.
     * @throws com.davils.kore.core.validation.report.ValidationException if [prefix] is not a valid prefix of a Web
     * Storage area.
     * @since 1.0.0
     */
    public fun inLocalStorage(prefix: String) {
        val area = webStorage(WebStorageArea.Local) { this.prefix = prefix }
        storage = keyValueStorage(webStorageValues(area))
    }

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
