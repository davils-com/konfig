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

package com.davils.konfig.store

import com.davils.katalog.core.memory.memoryProvider
import com.davils.konfig.store.fixture.ROOT
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.STATE
import com.davils.konfig.store.fixture.Server
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.withFiles
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.fileStorage
import com.davils.konfig.store.storage.memoryStorage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private const val ROUNDS: Int = 10
private const val BASE_PORT: Int = 1_000

private suspend fun applied(config: Config<Server>, transform: (Server) -> Server) {
    var result: ConfigResult = ConfigResult.Unchanged
    while (result !is ConfigResult.Applied) {
        result = config.update(transform = transform)
    }
}

private suspend fun raced(first: ConfigStorage, second: ConfigStorage) {
    withStore(first, block = { isWatching = false }) { one ->
        withStore(second, block = { isWatching = false }) { two ->
            val ports = one.opened(SERVER)
            val hosts = two.opened(SERVER)
            coroutineScope {
                launch {
                    repeat(
                        ROUNDS,
                    ) { round -> applied(ports) { server -> server.copy(port = BASE_PORT + round) } }
                }
                launch { repeat(ROUNDS) { round -> applied(hosts) { server -> server.copy(host = "host-$round") } } }
            }
            ports.reload()
            ports.value.value shouldBe Server(host = "host-${ROUNDS - 1}", port = BASE_PORT + ROUNDS - 1)
            ports.history() shouldHaveSize ROUNDS * 2
        }
    }
}

class ConcurrencyTest : FunSpec({
    coroutineTestScope = true

    context("two stores writing the same resource at the same time") {
        test("roll back no write of the other and lose no snapshot in memory") {
            val storage = memoryStorage()
            raced(storage, storage)
        }

        test("roll back no write of the other and lose no snapshot on two file systems") {
            val provider = memoryProvider()
            withFiles(provider) { first ->
                withFiles(provider) { second ->
                    raced(
                        first = fileStorage(first, root = ROOT, state = STATE),
                        second = fileStorage(second, root = ROOT, state = STATE),
                    )
                }
            }
        }
    }
})
