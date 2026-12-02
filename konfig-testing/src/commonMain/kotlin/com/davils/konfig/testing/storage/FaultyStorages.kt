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

/**
 * Wraps [storage] in a [FaultyStorage] that fails the calls and crashes after the mutations [block] declares, to
 * test how a store and an application handle a failing storage and a crash in the middle of a write.
 *
 * ```
 * val faulty = faultyStorage(memoryStorage()) {
 *     fail(StorageOperation.Lock, failure = StorageFailure.Locked)
 *     crashAfter = 3
 * }
 * ```
 *
 * @param storage the storage that holds the texts.
 * @param block declares the faults; none by default, so the storage only counts.
 * @return the faulty storage.
 * @throws com.davils.kore.core.validation.report.ValidationException if a fault counts from below 1 or lasts no
 * call, [FaultyStorageBuilder.crashAfter] is negative or more than
 * [com.davils.konfig.testing.TestingLimits.MAX_FAULTS] faults are declared.
 * @since 1.0.0
 */
public fun faultyStorage(storage: ConfigStorage, block: FaultyStorageBuilder.() -> Unit = {}): FaultyStorage {
    val builder = FaultyStorageBuilder(storage)
    builder.block()
    return builder.build()
}
