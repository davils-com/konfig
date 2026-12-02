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

package com.davils.konfig.core.internal

import com.davils.kaml.core.node.YamlEntry
import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.core.node.yamlNull
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.core.node.yamlSequence
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.configuration
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.fixture.Drawing
import com.davils.konfig.core.fixture.Figure
import com.davils.konfig.core.fixture.Forest
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.Server
import com.davils.konfig.core.fixture.environmentOf
import com.davils.konfig.core.fixture.layerOf
import com.davils.konfig.core.fixture.linesOf
import com.davils.konfig.core.fixture.templateOf
import com.davils.konfig.core.layer.ConfigLayers
import com.davils.konfig.core.resolve.resolver
import com.davils.kore.core.validation.violation.Severity
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.ContextualSerializer
import kotlinx.serialization.PolymorphicSerializer

private const val FOREST_TEXT: String = "forest"

private const val KEY: String = "key"
private const val LABEL_INDEX: Int = 3
private const val TEN: Int = 10
private const val VALUE: String = "value"

private val KEY_POINTER: JsonPointer = JsonPointer.of(KEY)
private val COMPLEX = yamlMapping(listOf(YamlEntry(key = yamlSequence(emptyList()), value = yamlScalar(1))))

class InternalsTest : FunSpec({
    context("node paths") {
        test("set values through mappings, sequences, scalars and absent places") {
            val sequence = yamlSequence(listOf(yamlScalar(1)))

            NodePaths.with(yamlScalar(1), KEY_POINTER, yamlScalar(2)) shouldBe yamlMapping { KEY to 2 }
            NodePaths.with(null, KEY_POINTER, yamlScalar(2)) shouldBe yamlMapping { KEY to 2 }
            NodePaths.with(
                sequence,
                JsonPointer.of("1"),
                yamlScalar(2),
            ) shouldBe yamlSequence(listOf(yamlScalar(1), yamlScalar(2)))
            NodePaths.with(sequence, JsonPointer.of("0"), yamlScalar(2)) shouldBe yamlSequence(listOf(yamlScalar(2)))
            shouldThrow<IllegalStateException> { NodePaths.with(sequence, JsonPointer.of("x"), yamlScalar(2)) }
            shouldThrow<IllegalStateException> { NodePaths.with(sequence, JsonPointer.of("3"), yamlScalar(2)) }
        }

        test("remove values only where they lie") {
            val sequence = yamlSequence(listOf(yamlMapping { KEY to 1 }, yamlScalar(2)))

            NodePaths.without(yamlScalar(1), KEY_POINTER) shouldBe yamlScalar(1)
            NodePaths.without(sequence, JsonPointer.of("x")) shouldBe sequence
            NodePaths.without(sequence, JsonPointer.of("5")) shouldBe sequence
            NodePaths.without(sequence, JsonPointer.of("1")) shouldBe yamlSequence(listOf(yamlMapping { KEY to 1 }))
            NodePaths.without(sequence, JsonPointer.of("0", KEY)) shouldBe
                yamlSequence(listOf(yamlMapping(emptyList()), yamlScalar(2)))
        }

        test("rename, read and measure keys of every kind") {
            NodePaths.renamed(yamlScalar(1), JsonPointer.of(KEY, VALUE), "other") shouldBe yamlScalar(1)
            NodePaths.keyOf(COMPLEX.entries.single()).shouldBeNull()
            NodePaths.textAt(COMPLEX, KEY_POINTER) shouldBe ""
            NodePaths.entriesOf(yamlScalar(1)).shouldBeEmpty()
            NodePaths.itemsOf(yamlScalar(1)).shouldBeEmpty()
            NodePaths.isSkeleton(yamlScalar(1)) shouldBe false
            NodePaths.relative(pointer = JsonPointer.of(VALUE), base = KEY_POINTER) shouldBe JsonPointer.ROOT
            listOf("", "x", "01", "-1", "１").forEach { token -> NodePaths.indexOf(token).shouldBeNull() }
            NodePaths.indexOf("0") shouldBe 0
            NodePaths.indexOf(TEN.toString()) shouldBe TEN
        }
    }

    context("words") {
        test("are upper snake case with a separator at every boundary of a word") {
            Words.wordOf("maxPool") shouldBe "MAX_POOL"
            Words.wordOf("URL") shouldBe "URL"
            Words.wordOf("ipV4Address") shouldBe "IP_V4_ADDRESS"
            Words.wordOf("v2Name") shouldBe "V2_NAME"
            Words.wordOf("a-b.c") shouldBe "A_B_C"
            listOf("", "_A", "A_", "A__B").forEach { word -> Words.isValidWord(word) shouldBe false }
            listOf("", "1A", "A-B", "A_", "A__B").forEach { prefix -> Words.isValidPrefix(prefix) shouldBe false }
            Words.isValidPrefix("A_1") shouldBe true
        }
    }

    context("shapes") {
        test("know leaves, wrappers and what they cannot see into") {
            Shapes.kindOf(PolymorphicSerializer(Any::class).descriptor) shouldBe Shapes.Kind.Opaque
            Shapes.kindOf(ContextualSerializer(Any::class).descriptor) shouldBe Shapes.Kind.Opaque
            Shapes.kindOf(Forest.serializer().descriptor.getElementDescriptor(LABEL_INDEX)) shouldBe Shapes.Kind.Leaf
            Shapes.isSecret(Forest.serializer().descriptor.getElementDescriptor(LABEL_INDEX)) shouldBe false
        }

        test("coerce a value without a property as text") {
            Coercion.coerced(null, "1") shouldBe yamlScalar("1")
        }
    }

    context("the walk") {
        val walk = ShapeWalk(Server.serializer().descriptor, "type")

        test("finds no secrets and no restart where it cannot navigate") {
            val secrets = walk.secretsAt(pointer = JsonPointer.of("nothing"), root = yamlNull(), value = yamlScalar(1))
            secrets.shouldBeEmpty()
            walk.restartAt(JsonPointer.of("port", "deeper"), yamlNull()).shouldBeNull()
            walk.navigate(JsonPointer.of("tags", "x"), null).shouldBeNull()
        }

        test("walks over values of an unexpected shape without failing") {
            val node = yamlMapping {
                "routes" to "abc"
                "database" to 1
                "labels" to yamlSequence(emptyList())
                "keys" to COMPLEX
            }

            val walked = walk.walk(node)

            walked.unknown.shouldBeEmpty()
            walked.secrets.shouldBeEmpty()
        }
    }

    context("the catalog") {
        test("stops at recursion, ignores merges inside maps and collisions inside sealed values") {
            val forest = configuration<Forest>(FOREST_TEXT)

            forest.environmentCollisions shouldContainExactly listOf(JsonPointer.of("_hidden"))
            forest.mergeOptions.sequencesAt.keys
                .shouldBeEmpty()
            SERVER.mergeOptions.sequencesAt.keys shouldBe setOf("/routes", "/tags")
        }
    }

    context("findings") {
        test("locate diagnostics of the schema") {
            val resolution = SERVER.resolver().resolve(emptyList())
            val findings = Findings(SERVER, resolution.origins)
            val diagnostic = ConfigDiagnostic(
                pointer = KEY_POINTER,
                code = ConfigurationViolationCodes.INVALID,
                severity = Severity.Warning,
                message = VALUE,
            )

            findings.located(listOf(diagnostic)) shouldContainExactly listOf(diagnostic)
            SchemaCheck.None.check(yamlNull()).shouldBeEmpty()
        }
    }

    context("models of every shape") {
        test("are walked, navigated and read from the environment without failing") {
            val forest = configuration<Forest>(FOREST_TEXT)
            val text = linesOf("tree:", "  name: a", "  children:", "    - name: b", "thing: ~", "? [x]", ": y")
            val walk = ShapeWalk(Forest.serializer().descriptor, "type")
            val variables = mapOf("APP_LABEL__X" to "1", "APP_THING__X" to "1")

            val resolution = forest.resolver().resolve(listOf(layerOf(forest, text)))

            resolution.origins.node shouldBe resolution.origins.node
            walk.restartAt(JsonPointer.of("tree", "children", "0", "name"), yamlNull()) shouldBe JsonPointer.of("tree")
            walk.navigate(JsonPointer.of("thing", "x"), null).shouldBeNull()
            SERVER.walk.navigate(JsonPointer.of("tags", "x", "y"), null).shouldBeNull()
            ConfigLayers.environment(forest, "APP", environmentOf(variables)).layers.shouldBeEmpty()
            Words.wordOf("a\u00e4b") shouldBe "A_B"
        }

        test("are written as templates") {
            val forest = configuration<Forest>(FOREST_TEXT)
            val drawing = configuration<Drawing>("drawing")

            templateOf(forest) shouldContain "thing: null"
            templateOf(drawing, Drawing(shape = Figure.Square(side = 1))) shouldContain "side: 1"
            val reading = ConfigLayers.overrides(drawing, mapOf(JsonPointer.of("shape", "side") to "2"))
            reading.layers.single().content shouldBe
                yamlScalar(2)
        }
    }
})
