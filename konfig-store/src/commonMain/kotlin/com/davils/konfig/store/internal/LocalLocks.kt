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

package com.davils.konfig.store.internal

import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.StorageFailure
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.Guard
import com.davils.kore.core.concurrency.OnceFlag
import com.davils.kore.core.concurrency.guard
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

internal class LocalLocks : NamedLocks {
    private val guard: Guard = guard()
    private val entries: MutableMap<String, Entry> = mutableMapOf()

    override suspend fun lock(name: String, timeout: Duration): ResourceLocking {
        val entry = guard.locked {
            val found = entries.getOrPut(name) { Entry() }
            found.users += 1
            found
        }
        val isLocked = entry.mutex.tryLock() || withTimeoutOrNull(timeout) { entry.mutex.lock() } != null
        if (!isLocked) {
            released(name, entry)
            return ResourceLocking.Failed(StorageFailure.Locked)
        }
        val once = OnceFlag()
        return ResourceLocking.Locked {
            if (once.trySet()) {
                entry.mutex.unlock()
                released(name, entry)
            }
        }
    }

    private fun released(name: String, entry: Entry) {
        guard.locked {
            entry.users -= 1
            if (entry.users == 0) entries.remove(name)
        }
    }

    private class Entry {
        val mutex: Mutex = Mutex()
        var users: Int = 0
    }
}
