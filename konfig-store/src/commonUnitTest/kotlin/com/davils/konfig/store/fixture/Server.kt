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

package com.davils.konfig.store.fixture

import com.davils.konfig.core.restart.RequiresRestart
import com.davils.konfig.core.secret.Secret
import kotlinx.serialization.Serializable

@Serializable
internal data class Server(
    val host: String = "localhost",
    val port: Int = 8080,
    @RequiresRestart
    val threads: Int = 4,
    val password: Secret? = null,
    val tokens: List<Secret> = emptyList(),
    val keys: Map<String, Secret> = emptyMap(),
    val tags: List<String> = emptyList(),
    val limits: Limits = Limits(),
)
