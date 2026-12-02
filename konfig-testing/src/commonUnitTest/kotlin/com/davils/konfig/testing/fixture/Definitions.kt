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

package com.davils.konfig.testing.fixture

import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.core.node.yamlSequence
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.configuration
import com.davils.konfig.core.policy.OnUnknown
import com.davils.konfig.testing.migration.MigrationContractBuilder

internal const val SERVER_ID: String = "server"

internal const val THIRD_VERSION: Int = 3

private const val ADDRESS: String = "address"
private const val HOST: String = "host"

private val ADDRESS_POINTER: JsonPointer = JsonPointer.of(ADDRESS)
private val HOST_POINTER: JsonPointer = JsonPointer.of(HOST)

internal val RENAMED: ConfigDefinition<ServerV2> = configuration(SERVER_ID) {
    version = 2
    unversioned = 1
    policies { onUnknown = OnUnknown.Keep }
    migration(from = 1) {
        up { rename(ADDRESS_POINTER, HOST) }
        down { rename(HOST_POINTER, ADDRESS) }
    }
}

internal val TYPED: ConfigDefinition<Server> = configuration(SERVER_ID) {
    version = THIRD_VERSION
    unversioned = 1
    policies { onUnknown = OnUnknown.Keep }
    migration(from = 1) {
        up { rename(ADDRESS_POINTER, HOST) }
        down { rename(HOST_POINTER, ADDRESS) }
    }
    migrate<ServerV2, Server>(from = 2, down = { server -> ServerV2(server.host, server.port) }) { server ->
        Server(host = server.host, port = server.port)
    }
}

internal val ONE_WAY: ConfigDefinition<ServerV2> = configuration(SERVER_ID) {
    version = 2
    unversioned = 1
    migration(from = 1) {
        up { rename(ADDRESS_POINTER, HOST) }
    }
}

internal val LOSSY: ConfigDefinition<ServerV2> = configuration(SERVER_ID) {
    version = 2
    unversioned = 1
    policies { onUnknown = OnUnknown.Keep }
    migration(from = 1) {
        up {
            rename(ADDRESS_POINTER, HOST)
            remove(JsonPointer.of(MigrationContractBuilder.DEFAULT_UNKNOWN_KEY))
        }
        down { remove(HOST_POINTER) }
    }
}

internal val FORGETFUL: ConfigDefinition<ServerV2> = configuration(SERVER_ID) {
    version = 2
    unversioned = 1
    policies { onUnknown = OnUnknown.Warn }
    migration(from = 1) {
        up { rename(ADDRESS_POINTER, HOST) }
        down {
            rename(HOST_POINTER, ADDRESS)
            remove(JsonPointer.of(MigrationContractBuilder.DEFAULT_UNKNOWN_KEY))
        }
    }
}

internal val FAILING: ConfigDefinition<ServerV2> = configuration(SERVER_ID) {
    version = 2
    unversioned = 1
    migration(from = 1) {
        up { error("The migration fails on purpose") }
    }
}

internal fun restless(): ConfigDefinition<Server> {
    var counter = 0
    return configuration(SERVER_ID) {
        version = THIRD_VERSION
        unversioned = 1
        policies { onUnknown = OnUnknown.Drop }
        migration(from = 1) {
            up {
                counter += 1
                rename(ADDRESS_POINTER, HOST)
                set(JsonPointer.of("port"), yamlScalar(counter))
            }
        }
        migration(from = 2) {
            up { setIfAbsent(JsonPointer.of("tags"), yamlSequence(emptyList())) }
        }
    }
}

internal val PLAIN: ConfigDefinition<Server> = configuration(SERVER_ID)

internal val VAULT: ConfigDefinition<Vault> = configuration("vault")

internal const val CHATTY_VERSIONS: Int = 41

internal fun chatty(): ConfigDefinition<Counter> {
    var counter = 0
    return configuration("counter") {
        version = CHATTY_VERSIONS
        policies { onUnknown = OnUnknown.Drop }
        for (from in 1 until CHATTY_VERSIONS) {
            migration(from = from) {
                up {
                    counter += 1
                    set(JsonPointer.of("n"), yamlScalar(counter))
                }
            }
        }
    }
}

internal fun flaky(): ConfigDefinition<ServerV2> {
    var counter = 0
    return configuration(SERVER_ID) {
        version = 2
        unversioned = 1
        policies { onUnknown = OnUnknown.Keep }
        migration(from = 1) {
            up {
                counter += 1
                check(counter % 2 == 1) { "The migration fails every second time" }
                rename(ADDRESS_POINTER, HOST)
            }
            down { rename(HOST_POINTER, ADDRESS) }
        }
    }
}

internal val BROKEN_DOWN: ConfigDefinition<ServerV2> = configuration(SERVER_ID) {
    version = 2
    unversioned = 1
    policies { onUnknown = OnUnknown.Keep }
    migration(from = 1) {
        up { rename(ADDRESS_POINTER, HOST) }
        down { error("The way back fails on purpose") }
    }
}

internal const val TINY_LENGTH: Int = 64

internal val TINY: ConfigDefinition<ServerV2> = configuration(SERVER_ID) {
    limits { maxTextLength = TINY_LENGTH }
}
