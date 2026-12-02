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

package com.davils.konfig.core.restart

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.configuration
import com.davils.konfig.core.fixture.Drawing
import com.davils.konfig.core.fixture.Figure
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.Server
import com.davils.konfig.core.secret.Secret
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe

private const val BOOT_PORT: Int = 8080
private const val NEW_PORT: Int = 9090

private val PORT_POINTER: JsonPointer = JsonPointer.of("port")

class RestartHoldingTest : FunSpec({
    context("hold") {
        test("keeps the boot value of a property that needs a restart and takes every other new value") {
            val holding = SERVER.restartHolding(Server(port = BOOT_PORT))

            val hold = holding.hold(
                Server(host = "new", port = NEW_PORT, database = Server().database.copy(password = Secret("p"))),
            )

            hold.value shouldBe Server(
                host = "new",
                port = BOOT_PORT,
                database = Server().database.copy(password = Secret("p")),
            )
            hold.pending shouldContainExactly listOf(PORT_POINTER)
            hold.isPending shouldBe true
            hold.toString() shouldBe "RestartHold(pending=[/port])"
            holding.boot shouldBe Server(port = BOOT_PORT)
            holding.toString() shouldBe "RestartHolding(server)"
        }

        test("holds nothing when no such property changed") {
            val hold = SERVER.restartHolding(Server()).hold(Server(host = "new"))

            hold.value shouldBe Server(host = "new")
            hold.pending.shouldBeEmpty()
            hold.isPending shouldBe false
        }

        test("holds a whole property below a marked one inside a sealed value and in a list") {
            val drawing = configuration<Drawing>("drawing")
            val boot = Drawing(shape = Figure.Square(side = 1), shapes = listOf(Figure.Square(side = 1)))
            val next = Drawing(shape = Figure.Square(side = 2), shapes = listOf(Figure.Square(side = 2)))

            val hold = drawing.restartHolding(boot).hold(next)

            hold.value shouldBe boot
            hold.pending shouldContainExactly listOf(
                JsonPointer.of("shape", "side"),
                JsonPointer.of("shapes", "0", "side"),
            )
        }

        test("falls back to the boot value when the held tree no longer fits the model") {
            val drawing = configuration<Drawing>("drawing")
            val boot = Drawing(shape = Figure.Circle(radius = 1))
            val next = Drawing(shape = Figure.Square(side = 2))

            val hold = drawing.restartHolding(boot).hold(next)

            hold.value shouldBe boot
            hold.pending shouldContainExactly listOf(JsonPointer.of("shape", "side"))
        }
    }

    context("acceptRestart") {
        test("makes a new value the boot value, so that nothing is pending for it") {
            val holding = SERVER.restartHolding(Server(port = BOOT_PORT)).acceptRestart(Server(port = NEW_PORT))

            holding.boot shouldBe Server(port = NEW_PORT)
            holding.hold(Server(port = NEW_PORT)).pending.shouldBeEmpty()
            holding.hold(Server(port = BOOT_PORT)).value shouldBe Server(port = NEW_PORT)
        }
    }
})
