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

package com.davils.konfig.core.change

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.Server
import com.davils.konfig.core.fixture.layerOf
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.resolve.Resolution
import com.davils.konfig.core.resolve.resolver
import com.davils.konfig.core.secret.Secret
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf

private const val CAUSES: Int = 9
private const val ROTATED: String = "rotated-secret"

class ConfigChangesTest : FunSpec({
    context("between") {
        test("names every changed value with its origin, cause and restart, never its value") {
            val resolution = SERVER.resolver().resolve(listOf(layerOf(SERVER, "port: 1\n")))
            val origins = resolution.shouldBeInstanceOf<Resolution.Resolved<Server>>().origins
            val before = Server()
            val after = Server(port = 1, tokens = listOf(Secret(ROTATED)))

            val changes = ConfigChanges.between(
                definition = SERVER,
                before = before,
                after = after,
                origins = origins,
                cause = ConfigChangeCause.Reloaded,
            )

            changes.map { change -> change.pointer } shouldContainExactly listOf(
                JsonPointer.of("port"),
                JsonPointer.of("tokens"),
            )
            changes.first().origin.shouldBeInstanceOf<ConfigOrigin.Document>()
            changes.first().isRestartRequired shouldBe true
            changes.last().isRestartRequired shouldBe false
            changes.last().origin shouldBe ConfigOrigin.Default
            changes.last().cause shouldBe ConfigChangeCause.Reloaded
            changes.joinToString() shouldNotContain ROTATED
            changes.first() shouldBe changes.first()
            changes.first() shouldNotBe changes.last()
            changes.first().hashCode() shouldBe changes.first().hashCode()
        }

        test("counts a secret whose value changed behind the same reference, and a removed value") {
            val resolution = SERVER.resolver().resolve(emptyList())
            val origins = resolution.shouldBeInstanceOf<Resolution.Resolved<Server>>().origins
            val before = Server(keys = mapOf("a" to Secret("old")))
            val after = Server(keys = mapOf("a" to Secret(ROTATED)))

            val rotated = ConfigChanges.between(
                definition = SERVER,
                before = before,
                after = after,
                origins = origins,
                cause = ConfigChangeCause.Renewed,
            )
            val removed = ConfigChanges.between(
                definition = SERVER,
                before = before,
                after = Server(),
                origins = origins,
                cause = ConfigChangeCause.Updated,
            )

            rotated.single().pointer shouldBe JsonPointer.of("keys", "a")
            removed.single().pointer shouldBe JsonPointer.of("keys", "a")
            ConfigChangeCause.entries.size shouldBe CAUSES
        }
    }
})
