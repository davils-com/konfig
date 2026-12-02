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

package com.davils.konfig.core.fixture

import com.davils.konfig.core.restart.RequiresRestart
import kotlinx.serialization.Polymorphic
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class Forest(
    @RequiresRestart
    val tree: Tree = Tree(),
    val groups: Map<String, Group> = emptyMap(),
    val odd: Odd = Odd.Pair(),
    val label: String = "x",
    val numbers: Map<Int, String> = emptyMap(),
    @SerialName("_hidden")
    val hidden: Int = 0,
    @Polymorphic
    val thing: Any? = null,
)
