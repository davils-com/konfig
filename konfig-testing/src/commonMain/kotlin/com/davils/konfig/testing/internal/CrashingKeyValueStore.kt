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

package com.davils.konfig.testing.internal

import com.davils.konfig.store.storage.KeyValueStore
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.testing.storage.StorageCrash
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.Guard
import com.davils.kore.core.concurrency.guard

internal class CrashingKeyValueStore(private val store: KeyValueStore, private val crashAfter: Int?) :
    KeyValueStore by store {
    private val guard: Guard = guard()
    private var passed: Int = 0

    val mutations: Int get() = guard.locked { passed }

    override suspend fun set(key: String, value: String): StorageFailure? {
        mutated()
        return store.set(key, value)
    }

    override suspend fun remove(key: String): StorageFailure? {
        mutated()
        return store.remove(key)
    }

    private fun mutated() {
        val isCrashing = guard.locked {
            val isDue = crashAfter?.let { count -> passed >= count } == true
            if (!isDue) passed += 1
            isDue
        }
        if (isCrashing) throw StorageCrash()
    }
}
