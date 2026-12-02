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

import com.davils.konfig.store.ConfigResult
import com.davils.konfig.store.storage.ResourceLock
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.testing.ContractViolation

internal object Expect {
    fun isTrue(condition: Boolean, what: String) {
        if (!condition) throw ContractViolation(what)
    }

    fun locked(locking: ResourceLocking, what: String): ResourceLock {
        val locked = locking as? ResourceLocking.Locked ?: throw ContractViolation("$what should lock, not $locking")
        return locked.lock
    }

    fun present(read: ResourceRead, what: String): ResourceRead.Present =
        read as? ResourceRead.Present ?: throw ContractViolation("$what should read a text, not $read")

    fun applied(result: ConfigResult, what: String) {
        if (result !is ConfigResult.Applied) throw ContractViolation("$what should be applied, not $result")
    }

    fun failed(result: ConfigResult, what: String): StorageFailure {
        val failed = result as? ConfigResult.Failed ?: throw ContractViolation("$what should fail, not $result")
        return failed.failure
    }
}
