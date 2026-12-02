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

package com.davils.konfig.core.document

import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.change.ConfigChangeCause
import com.davils.konfig.core.change.ConfigChanges
import com.davils.konfig.core.configuration
import com.davils.konfig.core.fixture.Hostile
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.Server
import com.davils.konfig.core.fixture.layerOf
import com.davils.konfig.core.fixture.linesOf
import com.davils.konfig.core.internal.Comments
import com.davils.konfig.core.layer.ConfigLayer
import com.davils.konfig.core.layer.LayerRole
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.core.plan.planner
import com.davils.konfig.core.resolve.Resolution
import com.davils.konfig.core.resolve.resolver
import com.davils.konfig.core.restart.restartHolding
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.testing.HostileFragments
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

private const val LONE: String = "lone \uD800 surrogate"
private const val SMALL: Int = 24

private val UNWRITABLE_SERVER: Server = Server(host = LONE)

class UnwritableTextsTest : FunSpec({
    context("comments of the model") {
        test("refuse a definition with a bidirectional override, an isolate, a control or a lone surrogate") {
            val failure = shouldThrow<ValidationException> { configuration<Hostile>("hostile") }

            val violations = failure.report.errors
            violations.map { violation -> violation.code } shouldBe
                List(violations.size) { ConfigurationViolationCodes.INVALID_COMMENT }
            listOf("/override", "/isolate", "/bell", "/next", "/surrogate", "/inner/mark").forEach { pointer ->
                failure.report.render() shouldContain pointer
            }
        }

        test("leave out a hostile comment line instead of failing") {
            HostileFragments.all.forEach { fragment -> Comments.isWritable("text $fragment") }
            Comments.isWritable("reads ‮ backwards") shouldBe false
            Comments.isWritable("plain words") shouldBe true
        }
    }

    context("values that YAML cannot carry") {
        test("refuse a template instead of throwing") {
            val refused = ConfigTemplates.rendering(SERVER, UNWRITABLE_SERVER)

            refused.shouldBeInstanceOf<TextRendering.Refused>().diagnostic.code shouldBe
                ConfigurationViolationCodes.UNWRITABLE
            refused.text shouldBe null
            refused.toString() shouldBe "Refused(konfig.unwritable)"
            val rendered = ConfigTemplates.rendering(SERVER).shouldBeInstanceOf<TextRendering.Rendered>()
            rendered.toString() shouldContain "characters"
        }

        test("refuse a text instead of throwing") {
            val content = yamlMapping { "host" to LONE }

            ConfigTexts.rendering(SERVER, null, content).shouldBeInstanceOf<TextRendering.Refused>()
            ConfigTexts.rendering(SERVER, null, yamlMapping { "host" to "a" }).text shouldBe $$"$version: 1\nhost: a\n"
        }

        test("reject a plan, report a change of everything and hold everything") {
            val resolution = SERVER.resolver().resolve(listOf(layerOf(SERVER, linesOf("host: a"))))
            val resolved = resolution.shouldBeInstanceOf<Resolution.Resolved<Server>>()

            val plan = SERVER.planner().update(resolved, ConfigScope.User, UNWRITABLE_SERVER)
            val changes = ConfigChanges.between(
                definition = SERVER,
                before = Server(),
                after = UNWRITABLE_SERVER,
                origins = resolved.origins,
                cause = ConfigChangeCause.Updated,
            )
            val hold = SERVER.restartHolding(Server()).hold(UNWRITABLE_SERVER)

            plan.isRejected shouldBe true
            plan.writes.shouldBeEmpty()
            plan.diagnostics.single().code shouldBe ConfigurationViolationCodes.UNWRITABLE
            changes.single().pointer shouldBe JsonPointer.ROOT
            changes.single().isRestartRequired shouldBe true
            hold.value shouldBe Server()
            hold.pending shouldContainExactly listOf(JsonPointer.ROOT)
        }

        test("reject a plan whose text would exceed the limits of the definition") {
            val limited = configuration<Server>("server") { limits { maxTextLength = SMALL } }
            val empty = ConfigLayer(
                origin = ConfigOrigin.Document(name = "new.yaml", scope = ConfigScope.User),
                role = LayerRole.Root,
                content = yamlMapping(emptyList()),
            )
            val resolution = limited.resolver().resolve(listOf(empty))
            val resolved = resolution.shouldBeInstanceOf<Resolution.Resolved<Server>>()

            val plan = limited.planner().update(
                resolved,
                ConfigScope.User,
                resolved.value.copy(host = "h".repeat(SMALL)),
            )

            plan.isRejected shouldBe true
            plan.writes.shouldBeEmpty()
            plan.diagnostics.single().code shouldBe ConfigurationViolationCodes.UNWRITABLE
        }

        test("reject defaults of the application that cannot be written") {
            val resolution = SERVER.resolver { defaults = UNWRITABLE_SERVER }.resolve(emptyList())

            resolution.shouldBeInstanceOf<Resolution.Rejected>().diagnostics.map { it.code } shouldContainExactly
                listOf(ConfigurationViolationCodes.UNWRITABLE)
        }
    }
})
