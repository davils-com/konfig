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

import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.StorageFailure

internal sealed interface Locked<out R> {
    data class Done<R>(val value: R) : Locked<R>

    data class Refused(val resource: Resource, val failure: StorageFailure) : Locked<Nothing>
}

internal inline fun <R> Locked<R>.valueOr(refused: (Locked.Refused) -> R): R = when (this) {
    is Locked.Done -> value
    is Locked.Refused -> refused(this)
}
