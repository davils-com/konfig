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

package com.davils.konfig.testing.storage

import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.testing.TestingLimits
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Declares the faults of a [FaultyStorage].
 *
 * At most [TestingLimits.MAX_FAULTS] faults are kept; a builder that declares more reports it once.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class FaultyStorageBuilder internal constructor(private val storage: ConfigStorage) :
    ValidatingBuilder<FaultyStorage>() {
    private val faults: MutableList<StorageFault> = mutableListOf()
    private var isOverflowing: Boolean = false

    override val subject: String get() = "faulty storage"

    /**
     * How many mutations, writes and deletes, reach the storage before the process crashes, or `null` for no crash.
     * The mutation after them and every later one throw [StorageCrash]; `0` crashes on the first mutation. A store
     * writes the blobs of its history, its journal, every resource, the commit marker and its manifest and deletes its
     * journal, one mutation each, so a crash after every count up to the mutations of a whole write crashes after
     * every step of its journal. Must not be negative.
     *
     * @since 1.0.0
     */
    public var crashAfter: Int? = null

    /**
     * Fails the calls [at] to `at + times - 1` of [operation], counted from 1, with [failure], without reaching the
     * storage. A failed write or delete still counts as a mutation for [crashAfter].
     *
     * @param operation the operation.
     * @param at the first call that fails, at least 1.
     * @param times how many calls in a row fail, at least 1.
     * @param failure what they fail with.
     * @since 1.0.0
     */
    public fun fail(
        operation: StorageOperation,
        at: Int = 1,
        times: Int = 1,
        failure: StorageFailure = StorageFailure.Unavailable,
    ) {
        checkOpen()
        if (faults.size >= TestingLimits.MAX_FAULTS) {
            isOverflowing = true
            return
        }
        faults += StorageFault(operation = operation, at = at, times = times, failure = failure)
    }

    override fun assemble(): FaultyStorage = FaultyStorage(
        storage = storage,
        faults = faults,
        crashAfter = crashAfter,
        isOverflowing = isOverflowing,
    )
}
