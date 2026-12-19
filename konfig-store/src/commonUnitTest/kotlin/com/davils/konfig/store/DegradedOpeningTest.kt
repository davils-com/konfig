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

import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.memoryStorage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.flow.first

private const val USER_TEXT: String = "server.yaml"

private const val SYSTEM_TEXT: String = "system/server.yaml"

private const val POLICY_TEXT: String = "policy/server.yaml"

private const val BROKEN: String = "host: [\n"

private const val SYSTEM_HOST: String = "system"

private const val POLICY_HOST: String = "policy"

private suspend fun ConfigStore.layered(isAllowed: Boolean = true): Opening<*> = open(SERVER) {
    scope(ConfigScope.System, SYSTEM_TEXT) { isReadOnly = true }
    scope(ConfigScope.User, USER_TEXT)
    scope(ConfigScope(POLICY_HOST), POLICY_TEXT) { isEnforced = true }
    isDegradedAllowed = isAllowed
}

private suspend fun ConfigStorage.seeded(vararg texts: Pair<String, String>): ConfigStorage {
    texts.forEach { [name, text] -> put(config(name), text) }
    return this
}

class DegradedOpeningTest : FunSpec({
    coroutineTestScope = true

    test("a broken text of the user leaves the shared defaults and is taken up again once it is valid") {
        val storage = memoryStorage()
        storage.seeded(SYSTEM_TEXT to linesOf("host: $SYSTEM_HOST"), USER_TEXT to BROKEN)
        withStore(storage) { store ->
            val opening = store.open(SERVER) {
                scope(ConfigScope.System, SYSTEM_TEXT) { isReadOnly = true }
                scope(ConfigScope.User, USER_TEXT)
                isDegradedAllowed = true
            }
            val server = opening.opened()
            server.isDegraded shouldBe true
            server.value.value.host shouldBe SYSTEM_HOST
            server.update { value -> value.copy(host = "mine") }.shouldBeInstanceOf<ConfigResult.Rejected>()
            storage.textOf(config(USER_TEXT)) shouldBe BROKEN
            storage.put(config(USER_TEXT), linesOf("host: user"))
            server.value.first { value -> value.host == "user" }.host shouldBe "user"
            server.isDegraded shouldBe false
        }
    }

    test("a broken shared text is left out as well, an enforced one never") {
        withStore(
            memoryStorage().seeded(SYSTEM_TEXT to BROKEN, POLICY_TEXT to linesOf("host: $POLICY_HOST")),
        ) { store ->
            val config = store.layered().shouldBeInstanceOf<Opening.Opened<*>>().config
            config.isDegraded shouldBe true
        }
        withStore(memoryStorage().seeded(POLICY_TEXT to BROKEN)) { store ->
            store.layered().shouldBeInstanceOf<Opening.Corrupt>()
        }
        withStore(memoryStorage().seeded(USER_TEXT to BROKEN)) { store ->
            store.layered(isAllowed = false).shouldBeInstanceOf<Opening.Corrupt>()
        }
    }
})
