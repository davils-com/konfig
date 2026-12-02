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

package com.davils.konfig.catalog.internal

import com.davils.konfig.catalog.LockProblem
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.OrderedMap

internal class LockReading(val versions: OrderedMap<String, OrderedMap<Int, String>>, val problems: List<LockProblem>) {
    fun highestOf(id: String): Int? = versions[id]?.run { keys.max() }

    fun hashOf(id: String, version: Int): String? = versions[id]?.get(version)

    companion object {
        fun empty(): LockReading = LockReading(OrderedMap(), emptyList())

        fun of(text: String?): LockReading {
            if (text == null) return empty()
            return VersionsLock.parse(text)
        }
    }
}
