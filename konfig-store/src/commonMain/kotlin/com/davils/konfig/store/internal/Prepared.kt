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

import com.davils.konfig.core.change.ConfigChangeCause

internal sealed interface Prepared<out T> {
    data class Ready<T>(val state: State<T>, val pending: List<Change>, val cause: ConfigChangeCause) : Prepared<T>

    data class Refused(val loading: Loading.Refusal) : Prepared<Nothing>
}
