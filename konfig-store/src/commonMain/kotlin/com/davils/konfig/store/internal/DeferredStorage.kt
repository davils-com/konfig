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

package com.davils.konfig.store.internal

import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceChange
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration

@OptIn(ExperimentalAtomicApi::class)
internal class DeferredStorage(override val kind: String, private val opener: suspend () -> OpenedStorage) :
    ConfigStorage {
    private val mutex: Mutex = Mutex()
    private val opened: AtomicReference<OpenedStorage?> = AtomicReference(null)
    private val released: AtomicBoolean = AtomicBoolean(false)

    private val current: ConfigStorage? get() = opened.load()?.storage

    override val isReadOnly: Boolean get() = current?.isReadOnly == true

    override suspend fun read(resource: Resource, maxSize: Long): ResourceRead = storage().read(resource, maxSize)

    override suspend fun write(
        resource: Resource,
        text: String,
        ifUnchanged: ResourceStamp?,
        isPrivate: Boolean,
    ): ResourceWrite =
        storage().write(resource = resource, text = text, ifUnchanged = ifUnchanged, isPrivate = isPrivate)

    override suspend fun delete(resource: Resource, ifUnchanged: ResourceStamp?): ResourceWrite =
        storage().delete(resource, ifUnchanged)

    override fun canonicalOf(resource: Resource, text: String): String = current?.canonicalOf(resource, text) ?: text

    override suspend fun list(area: ResourceArea, directory: String): ResourceListing = storage().list(area, directory)

    override suspend fun lock(resource: Resource, timeout: Duration): ResourceLocking =
        storage().lock(resource, timeout)

    override fun watch(): Flow<ResourceChange> = flow { emitAll(storage().watch()) }

    suspend fun release() {
        mutex.withLock {
            released.store(true)
            opened.load()?.run { close() }
        }
    }

    private suspend fun storage(): ConfigStorage = mutex.withLock {
        val current = opened.load() ?: opener().also { created -> opened.store(created) }
        if (released.load()) current.close()
        current.storage
    }

    override fun toString(): String = "DeferredStorage($kind, isOpened=${opened.load() != null})"
}
