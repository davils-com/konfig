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

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.configuration
import com.davils.konfig.core.policy.OnPlaintextSecret

private const val SERVER_ID: String = "server"
private const val ADDRESS: String = "address"

internal val SERVER: ConfigDefinition<Server> = configuration(SERVER_ID) {
    policies { onPlaintextSecret = OnPlaintextSecret.Allow }
}

internal val WINDOW: ConfigDefinition<Window> = configuration("window")

internal val EDITOR: ConfigDefinition<Editor> = configuration("editor")

internal val SERVER_V2: ConfigDefinition<Server> = configuration(SERVER_ID) {
    version = 2
    unversioned = 1
    policies { onPlaintextSecret = OnPlaintextSecret.Allow }
    migration(from = 1) {
        up { rename(JsonPointer.of(ADDRESS), "host") }
        down { rename(JsonPointer.of("host"), ADDRESS) }
    }
}

internal val SERVER_ONE_WAY: ConfigDefinition<Server> = configuration(SERVER_ID) {
    version = 2
    unversioned = 1
    migration(from = 1) {
        up { rename(JsonPointer.of(ADDRESS), "host") }
    }
}
