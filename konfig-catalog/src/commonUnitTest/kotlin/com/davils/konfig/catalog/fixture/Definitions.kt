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

package com.davils.konfig.catalog.fixture

import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.configuration

internal const val GATEWAY_ID: String = "gateway"

internal const val APPLICATION: String = "inventory"

internal val GATEWAY: ConfigDefinition<Gateway> = configuration(GATEWAY_ID)

internal val GATEWAY_RAISED: ConfigDefinition<GatewayRaised> = configuration(GATEWAY_ID) {
    version = 2
    migration(from = 1) { up { } }
}

internal val GATEWAY_UNMIGRATED: ConfigDefinition<GatewayRaised> = configuration(GATEWAY_ID) { version = 2 }

internal val GATEWAY_SAME_VERSION: ConfigDefinition<GatewayRaised> = configuration(GATEWAY_ID)

internal val GATEWAY_PLAIN: ConfigDefinition<GatewayPlain> = configuration(GATEWAY_ID) {
    version = 2
    migration(from = 1) { up { } }
}

internal val GATEWAY_NARROW: ConfigDefinition<GatewayNarrow> = configuration(GATEWAY_ID)

internal val GATEWAY_DESCRIBED: ConfigDefinition<GatewayDescribed> = configuration(GATEWAY_ID)

internal val GATEWAY_DEFAULT: ConfigDefinition<GatewayDefault> = configuration(GATEWAY_ID)

internal val GATEWAY_WIDE: ConfigDefinition<GatewayWide> = configuration(GATEWAY_ID)

internal val GATEWAY_LOWERED: ConfigDefinition<Gateway> = configuration(GATEWAY_ID)

internal val VAULT: ConfigDefinition<Vault> = configuration("vault")

internal val HOSTILE: ConfigDefinition<Hostile> = configuration("hostile")

internal fun tinyOf(id: String): ConfigDefinition<Tiny> = configuration(id)
