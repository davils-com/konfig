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

import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.StorageFailure

internal sealed interface Loading {
    data class Loaded(
        val units: List<LoadedUnit>,
        val watched: Set<Resource>,
        val diagnostics: List<ConfigDiagnostic>,
    ) :
        Loading

    sealed interface Refusal : Loading

    class Corrupt(
        val resource: Resource,
        val text: String,
        val stamp: ResourceStamp,
        val diagnostics: List<ConfigDiagnostic>,
        val isWritable: Boolean,
    ) : Refusal

    class TooNew(val resource: Resource, val stored: Int) : Refusal

    class Invalid(val diagnostics: List<ConfigDiagnostic>) : Refusal

    class Unavailable(val resource: Resource?, val failure: StorageFailure) : Refusal
}
