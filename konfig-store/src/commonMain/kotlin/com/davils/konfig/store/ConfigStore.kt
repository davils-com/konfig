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

package com.davils.konfig.store

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.ReasonCode
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.store.internal.DeferredStorage
import com.davils.konfig.store.internal.Engine
import com.davils.konfig.store.internal.Loading
import com.davils.konfig.store.internal.Outcomes
import com.davils.konfig.store.internal.Prepared
import com.davils.konfig.store.internal.Session
import com.davils.konfig.store.internal.StoreContext
import com.davils.konfig.store.internal.VersionStep
import com.davils.konfig.store.storage.StorageFailure
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.Guard
import com.davils.kore.core.concurrency.OnceFlag
import com.davils.kore.core.concurrency.guard

/**
 * A store of configurations on one storage, created by [configStore].
 *
 * The store opens configurations, collections of them and keeps the open ones until they or the store are closed.
 * It is safe to use from several coroutines. Opening reads the storage: it first settles the journal of a write that
 * an earlier process left unfinished, then reads, migrates and resolves the texts, and writes a migrated or repaired
 * text back. Every write takes the locks of the storage first; a lock not granted in time fails the write, which is
 * never done without it.
 *
 * @property configuration the validated declaration.
 * @since 1.0.0
 */
public class ConfigStore internal constructor(public val configuration: ConfigStoreConfiguration) : HealthIndicator {
    private val context: StoreContext = StoreContext(configuration, configuration.storage)
    private val guard: Guard = guard()
    private val open: MutableList<Config<*>> = mutableListOf()
    private val collections: MutableList<ConfigCollection<*>> = mutableListOf()
    private val closing: OnceFlag = OnceFlag()

    /**
     * The open configurations, the items of collections included.
     *
     * @since 1.0.0
     */
    public val configs: List<Config<*>> get() = guard.locked { open.toList() }

    /**
     * Whether [close] was called.
     *
     * @since 1.0.0
     */
    public val isClosed: Boolean get() = closing.isSet

    /**
     * Opens the configuration [definition].
     *
     * @param T the type of the model.
     * @param definition the configuration.
     * @param defaults the defaults beneath every text, or `null` for the defaults of the model.
     * @param block declares the scopes, the profiles, the overrides and the policies.
     * @return the open configuration, or why it could not be opened; [Opening.Unavailable] with
     * [StorageFailure.TooMany] beyond [StoreLimits.MAX_OPEN] open configurations and with
     * [StorageFailure.Unavailable] once the store is closed.
     * @throws com.davils.kore.core.validation.report.ValidationException if [block] breaks a rule.
     * @since 1.0.0
     */
    public suspend fun <T> open(
        definition: ConfigDefinition<T>,
        defaults: T? = null,
        block: OpeningBuilder.() -> Unit = {},
    ): Opening<T> {
        val builder = OpeningBuilder(definition.id)
        builder.block()
        val options = builder.build()
        val isFull = configs.size >= StoreLimits.MAX_OPEN
        val closed = Opening.Unavailable(resource = null, failure = StorageFailure.Unavailable).takeIf { isClosed }
        val full = Opening.Unavailable(resource = null, failure = StorageFailure.TooMany).takeIf { isFull }
        val engine = Engine(context = context, definition = definition, defaults = defaults, options = options)
        val opening = closed ?: full ?: opened(engine)
        reported(definition.id, opening)
        return opening
    }

    /**
     * Opens the collection of [definition] in [directory]: one configuration per resource `<name>.yaml` there, each
     * opened like [open] with its resource as the scope [com.davils.konfig.core.origin.ConfigScope.User].
     *
     * @param T the type of the model.
     * @param definition the configuration of every item.
     * @param directory the directory, such as `hosts`, or the empty text for the root.
     * @param defaults the defaults of every item.
     * @param block declares the options of every item, but no scope.
     * @return the collection, with the items found.
     * @throws IllegalArgumentException if [directory] is no name of a directory of resources.
     * @since 1.0.0
     */
    public suspend fun <T> collection(
        definition: ConfigDefinition<T>,
        directory: String,
        defaults: T? = null,
        block: OpeningBuilder.() -> Unit = {},
    ): ConfigCollection<T> {
        val collection = ConfigCollection(
            store = this,
            context = context,
            definition = definition,
            directory = directory,
            defaults = defaults,
            configure = block,
        )
        guard.locked { collections += collection }
        collection.start()
        return collection
    }

    /**
     * Opens the configuration of [definition] like [open] and returns it, or throws when it cannot be opened.
     *
     * ```kotlin
     * val server = store.openOrThrow(serverDefinition)
     * ```
     *
     * @param T the type of the configuration.
     * @param definition the definition.
     * @param defaults the defaults instead of those of the definition, or `null` for the definition's.
     * @param block the options of the open.
     * @return the open configuration.
     * @throws ConfigOpenException if the configuration is invalid, corrupt, newer than the definition or its storage
     * is unavailable; it holds the [Opening] that [open] returned.
     * @since 1.0.0
     */
    public suspend fun <T> openOrThrow(
        definition: ConfigDefinition<T>,
        defaults: T? = null,
        block: OpeningBuilder.() -> Unit = {},
    ): Config<T> {
        val opening = open(definition = definition, defaults = defaults, block = block)
        if (opening is Opening.Opened) return opening.config
        throw ConfigOpenException(id = definition.id, opening = opening)
    }

    /**
     * Closes every open configuration and collection and the file system a store set up by `onDisk` opened; closing
     * again does nothing.
     *
     * @since 1.0.0
     */
    public suspend fun close() {
        if (!closing.trySet()) return
        guard.locked { collections.toList() }.forEach { collection -> collection.close() }
        configs.forEach { config -> config.close() }
        val owned = configuration.storage as? DeferredStorage
        owned?.release()
    }

    /**
     * Returns the health of the store: down once it is closed, degraded while the last reload of an open
     * configuration failed or a coalesced write of one dropped its changes and no write succeeded since, up otherwise.
     *
     * @return the health.
     * @since 1.0.0
     */
    override suspend fun check(): Health {
        if (isClosed) return Health.down(ReasonCode.StateMatched)
        return Health.degraded(ReasonCode.StateMatched).takeIf { context.telemetry.degraded > 0 } ?: Health.Up
    }

    override fun toString(): String = "ConfigStore(${context.storage.kind}, open=${configs.size}, isClosed=$isClosed)"

    internal fun forget(collection: ConfigCollection<*>) {
        guard.locked { collections -= collection }
    }

    private suspend fun <T> opened(engine: Engine<T>): Opening<T> {
        val recovery = engine.writer.takeUnless { context.storage.isReadOnly }?.recover()
        if (recovery != null) return Opening.Unavailable(recovery.resource?.name, recovery.failure)
        return when (val prepared = engine.settled()) {
            is Prepared.Ready -> started(engine, prepared)
            is Prepared.Refused -> degraded(engine, prepared.loading)
        }
    }

    private suspend fun <T> degraded(engine: Engine<T>, loading: Loading.Refusal): Opening<T> {
        val ready = engine.degraded(loading) ?: return Outcomes.openingOf(loading, engine.definition.version)
        return started(engine, ready, degradation = loading)
    }

    private fun <T> started(
        engine: Engine<T>,
        ready: Prepared.Ready<T>,
        degradation: Loading.Refusal? = null,
    ): Opening<T> {
        val session = Session(
            engine,
            ready.state,
        ) { closed -> guard.locked { open.removeAll { found -> found.owns(closed) } } }
        val created = Config(session)
        guard.locked { open += created }
        session.start()
        degradation?.let(session::degrade)
        return Opening.Opened(created, ready.state.warnings)
    }

    private fun reported(id: String, opening: Opening<*>) {
        val outcome = Outcomes.nameOf(opening)
        context.telemetry.opened(outcome)
        val event = when (opening) {
            is Opening.Opened -> {
                val inspection = opening.config.inspect()
                ConfigEvent.Opened(
                    definition = id,
                    resources = inspection.resources.size,
                    versions = VersionStep(from = opening.config.migratedFrom, to = inspection.version),
                )
            }

            is Opening.Invalid, is Opening.Corrupt, is Opening.TooNew, is Opening.Unavailable -> {
                ConfigEvent.OpenFailed(definition = id, outcome = outcome, reasons = Outcomes.reasonsOf(opening))
            }
        }
        context.telemetry.emit(event)
    }
}
