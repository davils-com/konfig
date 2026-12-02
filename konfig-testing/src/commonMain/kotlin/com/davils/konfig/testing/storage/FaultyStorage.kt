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

package com.davils.konfig.testing.storage

import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceChange
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.testing.TestingLimits
import com.davils.konfig.testing.TestingViolationCodes
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.concurrency.Guard
import com.davils.kore.core.concurrency.guard
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/**
 * A [ConfigStorage] that passes every call to [storage] unless one of its [faults] fails it or a crash is due,
 * created by [faultyStorage].
 *
 * It counts the calls of every [StorageOperation] and the mutations, writes and deletes, that reached the crash check.
 * Once [crashAfter] mutations passed, the next mutation and every later one throw [StorageCrash] and reach the storage
 * no more; reads, listings, locks and the release of locks still pass, as a restarted process would find them. It is
 * safe to use from several coroutines at once; [watch] is the watch of [storage].
 *
 * @property storage the storage that holds the texts.
 * @property crashAfter how many mutations pass before the crash, or `null` for no crash.
 * @since 1.0.0
 */
public class FaultyStorage internal constructor(
    public val storage: ConfigStorage,
    faults: List<StorageFault>,
    public val crashAfter: Int?,
    private val isOverflowing: Boolean,
) : ConfigStorage, Validatable {
    private val guard: Guard = guard()
    private val calls: IntArray = IntArray(StorageOperation.entries.size)
    private var passed: Int = 0
    private var hasCrashed: Boolean = false

    /**
     * The faults, in the order they were declared; the first that matches a call fails it.
     *
     * @since 1.0.0
     */
    public val faults: List<StorageFault> = faults.immutableList()

    /**
     * The kind of [storage].
     *
     * @since 1.0.0
     */
    override val kind: String get() = storage.kind

    /**
     * Whether [storage] can only be read.
     *
     * @since 1.0.0
     */
    override val isReadOnly: Boolean get() = storage.isReadOnly

    /**
     * How many mutations passed the crash check, failed ones included.
     *
     * @since 1.0.0
     */
    public val mutations: Int get() = guard.locked { passed }

    /**
     * Whether the crash happened.
     *
     * @since 1.0.0
     */
    public val isCrashed: Boolean get() = guard.locked { hasCrashed }

    /**
     * Returns how many times [operation] was called.
     *
     * @param operation the operation.
     * @return the number of calls, failed and crashed ones included.
     * @since 1.0.0
     */
    public fun callsOf(operation: StorageOperation): Int = guard.locked { calls[operation.ordinal] }

    /**
     * Reads [resource] from [storage] unless a fault fails the read.
     *
     * @param resource the resource.
     * @param maxSize the most bytes to read.
     * @return what [storage] read, or the failure of the fault.
     * @since 1.0.0
     */
    override suspend fun read(resource: Resource, maxSize: Long): ResourceRead =
        failureOf(StorageOperation.Read)?.let(ResourceRead::Failed) ?: storage.read(resource, maxSize)

    /**
     * Writes [text] to [resource] of [storage] unless the crash is due or a fault fails the write.
     *
     * @param resource the resource.
     * @param text the new text.
     * @param ifUnchanged the stamp the resource must have, or `null`.
     * @param isPrivate whether the text may hold secrets.
     * @return what [storage] answered, or the failure of the fault.
     * @throws StorageCrash if the crash is due.
     * @since 1.0.0
     */
    override suspend fun write(
        resource: Resource,
        text: String,
        ifUnchanged: ResourceStamp?,
        isPrivate: Boolean,
    ): ResourceWrite {
        val failure = mutationFailureOf(StorageOperation.Write)
        return failure?.let(ResourceWrite::Failed) ?: storage.write(
            resource = resource,
            text = text,
            ifUnchanged = ifUnchanged,
            isPrivate = isPrivate,
        )
    }

    /**
     * Deletes [resource] of [storage] unless the crash is due or a fault fails the delete.
     *
     * @param resource the resource.
     * @param ifUnchanged the stamp the resource must have, or `null`.
     * @return what [storage] answered, or the failure of the fault.
     * @throws StorageCrash if the crash is due.
     * @since 1.0.0
     */
    override suspend fun delete(resource: Resource, ifUnchanged: ResourceStamp?): ResourceWrite {
        val failure = mutationFailureOf(StorageOperation.Delete)
        return failure?.let(ResourceWrite::Failed) ?: storage.delete(resource, ifUnchanged)
    }

    /**
     * Lists [directory] of [area] in [storage] unless a fault fails the listing.
     *
     * @param area the area.
     * @param directory the directory.
     * @return what [storage] listed, or the failure of the fault.
     * @since 1.0.0
     */
    override suspend fun list(area: ResourceArea, directory: String): ResourceListing =
        failureOf(StorageOperation.List)?.let(ResourceListing::Failed) ?: storage.list(area, directory)

    /**
     * Takes the lock of [resource] in [storage] unless a fault fails it.
     *
     * @param resource the resource.
     * @param timeout how long to wait.
     * @return the lock of [storage], or the failure of the fault.
     * @since 1.0.0
     */
    override suspend fun lock(resource: Resource, timeout: Duration): ResourceLocking =
        failureOf(StorageOperation.Lock)?.let(ResourceLocking::Failed) ?: storage.lock(resource, timeout)

    /**
     * Returns the changes [storage] reports.
     *
     * @return the changes.
     * @since 1.0.0
     */
    override fun watch(): Flow<ResourceChange> = storage.watch()

    override fun ValidationScope.validate() {
        if (faults.any { fault -> fault.at < 1 || fault.times < 1 }) {
            fail(::faults, "must count from call 1 and last at least one call", TestingViolationCodes.INVALID_FAULT)
        }
        if (crashAfter?.let { count -> count < 0 } == true) {
            fail(::crashAfter, "must not be negative", TestingViolationCodes.INVALID_FAULT)
        }
        if (isOverflowing) {
            fail(::faults, "may hold at most ${TestingLimits.MAX_FAULTS} faults", TestingViolationCodes.TOO_MANY)
        }
    }

    /**
     * Returns the storage, the faults and the counts.
     *
     * @return the faulty storage.
     * @since 1.0.0
     */
    override fun toString(): String =
        "FaultyStorage($storage, faults=${faults.size}, mutations=$mutations, isCrashed=$isCrashed)"

    private fun mutationFailureOf(operation: StorageOperation): StorageFailure? {
        val isCrashing = guard.locked {
            val isDue = hasCrashed || crashAfter?.let { count -> passed >= count } == true
            hasCrashed = isDue
            if (!isDue) passed += 1
            isDue
        }
        if (isCrashing) {
            guard.locked { calls[operation.ordinal] += 1 }
            throw StorageCrash()
        }
        return failureOf(operation)
    }

    private fun failureOf(operation: StorageOperation): StorageFailure? {
        val call = guard.locked {
            calls[operation.ordinal] += 1
            calls[operation.ordinal]
        }
        val fault = faults.firstOrNull { candidate -> candidate.operation == operation && candidate.isFailing(call) }
        return fault?.failure
    }
}
