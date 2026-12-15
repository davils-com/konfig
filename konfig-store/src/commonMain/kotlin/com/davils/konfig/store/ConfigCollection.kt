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

import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.internal.Refusals
import com.davils.konfig.store.internal.ResourceNames
import com.davils.konfig.store.internal.StoreContext
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceChange
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.StorageFailure
import com.davils.kore.core.concurrency.OnceFlag
import com.davils.kore.core.naming.NameRule
import com.davils.kore.core.naming.nameRule
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val EXTENSION: String = ".yaml"
private const val INVALID_NAME: String = "The name of an item is no lower-case kebab name"

private val ITEM: NameRule = nameRule {
    maxLength = StoreLimits.MAX_ITEM_NAME_LENGTH
    example = "staging"
}

/**
 * The configurations of one definition kept as one resource per item, `<name>.yaml` in a directory, such as the
 * hosts of an application, created by [ConfigStore.collection].
 *
 * The collection opens every item it finds, at most [StoreLimits.MAX_COLLECTION_ITEMS], and follows the directory
 * while its store watches. Its items are closed with it, and it is closed with its store. It is safe to use from
 * several coroutines.
 *
 * @since 1.0.0
 */
public class ConfigCollection<T> internal constructor(
    private val store: ConfigStore,
    private val context: StoreContext,
    definition: ConfigDefinition<T>,
    directory: String,
    private val defaults: T?,
    private val configure: OpeningBuilder.() -> Unit,
) {
    init {
        val isValid = directory.isEmpty() || ResourceNames.isValid(ResourceArea.Config, directory)
        require(isValid) { "The directory of a collection is no name of a directory of resources" }
    }

    /**
     * The configuration of every item.
     *
     * @since 1.0.0
     */
    @Suppress("CanBePrimaryConstructorProperty")
    public val definition: ConfigDefinition<T> = definition

    /**
     * The directory of the items, such as `hosts`, or the empty text for the root.
     *
     * @since 1.0.0
     */
    @Suppress("CanBePrimaryConstructorProperty")
    public val directory: String = directory

    private val mutex: Mutex = Mutex()
    private val closing: OnceFlag = OnceFlag()
    private val mutableItems: MutableStateFlow<Map<String, Config<T>>> = MutableStateFlow(emptyMap())
    private val mutableRefused: MutableStateFlow<Map<String, Opening<T>>> = MutableStateFlow(emptyMap())
    private var follower: Job? = null

    /**
     * The open items by their names.
     *
     * @since 1.0.0
     */
    public val items: StateFlow<Map<String, Config<T>>> = mutableItems.asStateFlow()

    /**
     * The items that could not be opened, by their names, with why.
     *
     * @since 1.0.0
     */
    public val refused: StateFlow<Map<String, Opening<T>>> = mutableRefused.asStateFlow()

    /**
     * Whether [close] was called.
     *
     * @since 1.0.0
     */
    public val isClosed: Boolean get() = closing.isSet

    /**
     * Writes [value] as the item [name], creating it if needed.
     *
     * @param name the name, a lower-case kebab name of at most [StoreLimits.MAX_ITEM_NAME_LENGTH] characters.
     * @param value the value.
     * @return the result of the write; [ConfigResult.Rejected] for an invalid name.
     * @since 1.0.0
     */
    public suspend fun put(name: String, value: T): ConfigResult =
        Refusals.rejected(StoreViolationCodes.INVALID_NAME, INVALID_NAME).takeUnless { ITEM.matches(name) }
            ?: putValid(name, value)

    /**
     * Deletes the item [name] through the journal of the store and closes it.
     *
     * @param name the name.
     * @return the result; [ConfigResult.Unchanged] if there is no such item.
     * @since 1.0.0
     */
    public suspend fun remove(name: String): ConfigResult = mutex.withLock { removed(name) }

    /**
     * Reads the directory again: opens new items and closes the items whose resources are gone.
     *
     * @return [ConfigResult.Unchanged], or [ConfigResult.Failed] if the directory cannot be listed.
     * @since 1.0.0
     */
    public suspend fun refresh(): ConfigResult = mutex.withLock { ConfigResult.Closed.takeIf { isClosed } ?: listed() }

    /**
     * Closes every item and stops following the directory; closing again does nothing.
     *
     * @since 1.0.0
     */
    public suspend fun close() {
        if (!closing.trySet()) return
        follower?.cancel()
        mutex.withLock {
            items.value.values.forEach { config -> config.close() }
            mutableItems.value = emptyMap()
        }
        store.forget(this)
    }

    override fun toString(): String = "ConfigCollection(${definition.id}, items=${items.value.size})"

    @OptIn(FlowPreview::class)
    internal suspend fun start() {
        refresh()
        if (!context.configuration.isWatching) return
        val watched = context.storage.watch().onStart { emit(ResourceChange.Resynchronized) }
        val changes = watched.filter { change ->
            change !is ResourceChange.Changed || change.resource.directory == directory
        }
        follower = context.configuration.scope.launch(start = CoroutineStart.UNDISPATCHED) {
            changes.debounce(context.configuration.watchDebounce).collect { refresh() }
        }
    }

    private suspend fun putValid(name: String, value: T): ConfigResult {
        val config = mutex.withLock { items.value[name] ?: opened(name) } ?: return refusalOf(name)
        val result = config.update { value }
        return result.takeUnless { found -> found == ConfigResult.Unchanged } ?: config.created()
    }

    private suspend fun removed(name: String): ConfigResult {
        val config = items.value[name] ?: return ConfigResult.Unchanged
        val result = config.erase()
        if (result is ConfigResult.Applied) {
            config.close()
            mutableItems.value -= name
        }
        return result
    }

    private suspend fun listed(): ConfigResult = when (
        val listing = context.storage.list(
            ResourceArea.Config,
            directory,
        )
    ) {
        is ResourceListing.Listed -> refreshed(namesOf(listing.names))
        is ResourceListing.Failed -> ConfigResult.Failed(directory, listing.failure)
    }

    private suspend fun refreshed(present: Set<String>): ConfigResult {
        val gone = items.value.keys - present
        gone.forEach { name -> items.value.getValue(name).close() }
        mutableItems.value -= gone
        mutableRefused.value = mutableRefused.value.filterKeys { name -> name in present }
        val fresh = (present - items.value.keys).sorted()
        fresh.forEach { name -> opened(name) }
        return ConfigResult.Unchanged
    }

    private suspend fun opened(name: String): Config<T>? {
        val isFull = items.value.size >= StoreLimits.MAX_COLLECTION_ITEMS
        val full = Opening.Unavailable(resource = name, failure = StorageFailure.TooMany)
        val opening = full.takeIf { isFull } ?: store.open(definition, defaults) {
            configure()
            scope(ConfigScope.User, resourceOf(name))
        }
        val config = when (opening) {
            is Opening.Opened -> opening.config
            is Opening.Invalid, is Opening.Corrupt, is Opening.TooNew, is Opening.Unavailable -> null
        }
        if (config == null) {
            mutableRefused.value += name to opening
            return null
        }
        mutableItems.value += name to config
        mutableRefused.value -= name
        return config
    }

    private fun refusalOf(name: String): ConfigResult {
        val opening = refused.value[name]
        val unavailable = opening as? Opening.Unavailable
        return unavailable?.let { found -> ConfigResult.Failed(found.resource, found.failure) }
            ?: ConfigResult.Failed(resourceOf(name), StorageFailure.Corrupt)
    }

    private fun namesOf(names: List<String>): Set<String> {
        val items = names.mapNotNull { name -> name.removeSuffix(EXTENSION).takeIf { name.endsWith(EXTENSION) } }
        return items.filterTo(linkedSetOf(), ITEM::matches)
    }

    private fun resourceOf(name: String): String {
        val parts = listOf(directory, "$name$EXTENSION")
        return parts.filter(String::isNotEmpty).joinToString("/")
    }
}
