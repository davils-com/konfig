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
import com.davils.konfig.store.storage.ResourceLock
import com.davils.konfig.store.storage.ResourceLocking
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.time.Duration

internal suspend fun <R> ConfigStorage.locked(
    resources: List<Resource>,
    timeout: Duration,
    block: suspend () -> R,
): Locked<R> {
    val held = mutableListOf<ResourceLock>()
    try {
        resources.forEach { resource ->
            when (val locking = lock(resource, timeout)) {
                is ResourceLocking.Locked -> held += locking.lock
                is ResourceLocking.Failed -> return Locked.Refused(resource, locking.failure)
            }
        }
        return Locked.Done(block())
    } finally {
        withContext(NonCancellable) { held.asReversed().forEach { lock -> lock.release() } }
    }
}
