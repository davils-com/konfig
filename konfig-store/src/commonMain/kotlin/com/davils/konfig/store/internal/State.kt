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
import com.davils.konfig.core.layer.ConfigLayer
import com.davils.konfig.core.resolve.Resolution
import com.davils.konfig.store.storage.Resource

internal class State<T>(
    val units: List<LoadedUnit>,
    val watched: Set<Resource>,
    val extra: List<ConfigLayer>,
    val resolution: Resolution.Resolved<T>,
    val warnings: List<ConfigDiagnostic>,
) {
    val value: T get() = resolution.value

    val migratedFrom: List<Int> get() = VersionStep.originsOf(units.map(LoadedUnit::migratedFrom))

    val isNewer: Boolean get() = units.any(LoadedUnit::isNewer)
}
