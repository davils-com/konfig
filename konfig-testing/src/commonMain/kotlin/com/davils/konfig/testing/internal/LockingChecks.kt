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

package com.davils.konfig.testing.internal

import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.testing.storage.StorageCheck
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlin.time.Duration

private const val FIRST: String = "first"
private const val SECOND: String = "second"
private const val TAKING: String = "Taking a free lock"
private val REFUSED: ResourceLocking = ResourceLocking.Failed(StorageFailure.Locked)

internal class LockingChecks(
    private val group: String,
    private val subject: suspend (suspend (Locker) -> Unit) -> Unit,
) {
    fun checks(): List<StorageCheck> = listOf(
        check("grants a lock to one holder at a time") { locker ->
            val held = Expect.locked(locker.lock(FIRST, ContractTexts.LONG), TAKING)
            expect("Taking a held lock without waiting", locker.lock(FIRST, Duration.ZERO)) toBe REFUSED
            held.release()
        },
        check("gives up waiting for a held lock after its timeout") { locker ->
            val held = Expect.locked(locker.lock(FIRST, ContractTexts.LONG), TAKING)
            expect("Waiting for a held lock", locker.lock(FIRST, ContractTexts.SHORT)) toBe REFUSED
            held.release()
        },
        check("grants a released lock again and ignores a repeated release") { locker ->
            val first = Expect.locked(locker.lock(FIRST, ContractTexts.LONG), TAKING)
            first.release()
            first.release()
            val second = Expect.locked(locker.lock(FIRST, Duration.ZERO), "Taking a released lock")
            first.release()
            val stale = locker.lock(FIRST, Duration.ZERO)
            expect("Taking a lock a stale release did not free", stale) toBe REFUSED
            second.release()
        },
        check("hands a released lock to a holder that waits for it") { locker ->
            coroutineScope {
                val held = Expect.locked(locker.lock(FIRST, ContractTexts.LONG), TAKING)
                val waiting = async { locker.lock(FIRST, ContractTexts.LONG) }
                delay(ContractTexts.SHORT)
                held.release()
                val handed = Expect.locked(waiting.await(), "Waiting for a lock that is released")
                handed.release()
            }
        },
        check("keeps the locks of different names apart") { locker ->
            val first = Expect.locked(locker.lock(FIRST, ContractTexts.LONG), TAKING)
            val second = Expect.locked(locker.lock(SECOND, Duration.ZERO), "Taking another lock")
            first.release()
            second.release()
        },
    )

    private fun check(name: String, body: suspend (Locker) -> Unit): StorageCheck =
        StorageCheck(group = group, name = name) { subject { locker -> body(locker) } }
}
