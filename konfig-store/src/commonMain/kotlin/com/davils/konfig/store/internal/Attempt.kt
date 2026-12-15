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

internal sealed interface Attempt<out T> {
    val valueOrNull: T?

    data class Ok<T>(val value: T) : Attempt<T> {
        override val valueOrNull: T
            get() = value
    }

    data class Refused(val resource: Resource?, val failure: StorageFailure) : Attempt<Nothing> {
        override val valueOrNull: Nothing?
            get() = null
    }
}
