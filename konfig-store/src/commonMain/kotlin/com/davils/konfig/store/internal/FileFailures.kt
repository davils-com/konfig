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

import com.davils.katalog.core.file.FileFailure
import com.davils.konfig.store.storage.StorageFailure
import kotlin.reflect.KClass

internal object FileFailures {
    private val FAILURES: Map<KClass<out FileFailure>, StorageFailure> = mapOf(
        FileFailure.Locked::class to StorageFailure.Locked,
        FileFailure.TimedOut::class to StorageFailure.Locked,
        FileFailure.LimitExceeded::class to StorageFailure.TooLarge,
        FileFailure.AccessDenied::class to StorageFailure.AccessDenied,
        FileFailure.ConfinementBreach::class to StorageFailure.AccessDenied,
        FileFailure.Unsupported::class to StorageFailure.Unsupported,
        FileFailure.Unavailable::class to StorageFailure.Unavailable,
        FileFailure.NotMounted::class to StorageFailure.Unavailable,
        FileFailure.Overloaded::class to StorageFailure.Unavailable,
        FileFailure.Corrupt::class to StorageFailure.Corrupt,
        FileFailure.WrongKind::class to StorageFailure.Unsupported,
    )

    fun of(failure: FileFailure): StorageFailure = FAILURES[failure::class] ?: StorageFailure.Failed

    fun isConflict(failure: FileFailure): Boolean =
        failure is FileFailure.Conflict || failure == FileFailure.AlreadyExists
}
