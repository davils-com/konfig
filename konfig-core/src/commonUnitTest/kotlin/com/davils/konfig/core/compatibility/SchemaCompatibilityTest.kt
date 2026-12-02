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

package com.davils.konfig.core.compatibility

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kaml.schema.JsonSchemaLimits
import com.davils.kaml.schema.model.JsonSchemaNode
import com.davils.kaml.schema.model.JsonSchemaObject
import com.davils.kaml.schema.model.JsonSchemaParsing
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.configuration
import com.davils.konfig.core.fixture.PlainVault
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.Vault
import com.davils.konfig.core.fixture.linesOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf

private const val TYPE_OBJECT_TEXT: String = "type: object"
private const val PROPERTIES_TEXT: String = "properties:"
private const val TYPE_ARRAY_TEXT: String = "type: array"

private const val STRING: String = "type: string"
private const val INTEGER: String = "type: integer"

private fun schemaOf(text: String): JsonSchemaObject {
    val parsing = JsonSchemaNode.parse(text, JsonSchemaLimits.Relaxed)
    return parsing.shouldBeInstanceOf<JsonSchemaParsing.Parsed>().schema.shouldBeInstanceOf<JsonSchemaObject>()
}

private fun property(vararg lines: String): JsonSchemaObject {
    val indented = lines.map { line -> "    $line" }
    return schemaOf((listOf(TYPE_OBJECT_TEXT, PROPERTIES_TEXT, "  value:") + indented).joinToString(separator = "\n"))
}

private fun kindsOf(old: JsonSchemaObject, new: JsonSchemaObject): List<SchemaChangeKind> =
    SchemaCompatibility.compare(old = old, new = new).changes.map { change -> change.kind }

private fun nested(depth: Int): JsonSchemaObject {
    val lines = (0 until depth).flatMap { level ->
        val indent = "  ".repeat(level * 2)
        listOf("${indent}type: object", "${indent}properties:", "$indent  a:")
    }
    return schemaOf((lines + ("  ".repeat(depth * 2) + STRING)).joinToString(separator = "\n"))
}

class SchemaCompatibilityTest : FunSpec({
    context("classification") {
        test("finds nothing between equal schemas and calls them compatible") {
            val comparison = SchemaCompatibility.compare(old = SERVER.schema, new = SERVER.schema)

            comparison.changes.shouldBeEmpty()
            comparison.compatibility shouldBe Compatibility.Compatible
            comparison.isTruncated shouldBe false
            comparison.toString() shouldBe "SchemaComparison(Compatible, changes=0, isTruncated=false)"
        }

        test("needs a migration for a change of type and is breaking without one") {
            val old = property(STRING)
            val new = property(INTEGER)

            val unmigrated = SchemaCompatibility.compare(old = old, new = new)
            val migrated = SchemaCompatibility.compare(old = old, new = new, hasMigration = true)

            unmigrated.changes shouldContainExactly listOf(
                SchemaChange(JsonPointer.of("value"), SchemaChangeKind.TypeChanged, "type"),
            )
            unmigrated.compatibility shouldBe Compatibility.Breaking
            migrated.compatibility shouldBe Compatibility.RequiresMigration
            migrated.hasMigration shouldBe true
        }

        test("is breaking for a secret that is no longer one, even with a migration") {
            val vault = configuration<Vault>("vault").schema
            val plain = configuration<PlainVault>("vault").schema

            val comparison = SchemaCompatibility.compare(old = vault, new = plain, hasMigration = true)

            comparison.compatibility shouldBe Compatibility.Breaking
            comparison.changes.map { change -> change.kind } shouldContain SchemaChangeKind.NoLongerSecret
            comparison.changes.map { change -> change.kind } shouldContain SchemaChangeKind.DefaultChanged
            kindsOf(old = plain, new = vault) shouldContain SchemaChangeKind.BecameSecret
        }
    }

    context("types") {
        test("widens an integer to a number, a constant to a text, anything to any value and a value to null") {
            kindsOf(
                old = property(INTEGER),
                new = property("type: number"),
            ) shouldBe listOf(SchemaChangeKind.TypeWidened)
            kindsOf(
                old = property("type: number"),
                new = property(INTEGER),
            ) shouldBe listOf(SchemaChangeKind.TypeChanged)
            kindsOf(
                old = property("enum: [a, b]"),
                new = property(STRING),
            ) shouldBe listOf(SchemaChangeKind.TypeWidened)
            kindsOf(old = property(STRING), new = property("enum: [a]")) shouldBe listOf(SchemaChangeKind.TypeChanged)
            kindsOf(
                old = property(TYPE_OBJECT_TEXT),
                new = property("{}"),
            ) shouldBe listOf(SchemaChangeKind.TypeWidened)
            kindsOf(
                old = property(TYPE_ARRAY_TEXT),
                new = property(STRING),
            ) shouldBe listOf(SchemaChangeKind.TypeChanged)
            kindsOf(old = property(STRING), new = property("anyOf: [{type: string}, {type: \"null\"}]")) shouldBe
                listOf(SchemaChangeKind.TypeWidened)
            kindsOf(old = property("anyOf: [{type: string}, {type: \"null\"}]"), new = property(STRING)) shouldBe
                listOf(SchemaChangeKind.TypeChanged)
        }
    }

    context("objects and collections") {
        test("lists properties and required keys that came and went") {
            val old = schemaOf(
                linesOf(
                    TYPE_OBJECT_TEXT,
                    PROPERTIES_TEXT,
                    "  a: {type: string}",
                    "  b: {type: string}",
                    "required: [a]",
                ),
            )
            val new = schemaOf(
                linesOf(
                    TYPE_OBJECT_TEXT,
                    PROPERTIES_TEXT,
                    "  b: {type: string}",
                    "  c: {type: string}",
                    "  d: {type: string}",
                    "required: [d]",
                ),
            )

            val changes = SchemaCompatibility.compare(old = old, new = new).changes
            changes.map { change -> change.pointer to change.kind } shouldBe listOf(
                JsonPointer.of("a") to SchemaChangeKind.PropertyRemoved,
                JsonPointer.of("c") to SchemaChangeKind.PropertyAdded,
                JsonPointer.of("d") to SchemaChangeKind.RequiredAdded,
                JsonPointer.of("a") to SchemaChangeKind.RequiredRemoved,
            )
        }

        test("follows items, map values and map keys") {
            val oldList = property(TYPE_ARRAY_TEXT, "items: {type: string}")
            val newList = property(TYPE_ARRAY_TEXT, "items: {type: integer}")
            val oldMap = property(
                TYPE_OBJECT_TEXT,
                "additionalProperties: {type: string}",
                "propertyNames: {enum: [a]}",
            )
            val newMap = property(
                TYPE_OBJECT_TEXT,
                "additionalProperties: {type: integer}",
                "propertyNames: {enum: [b]}",
            )

            SchemaCompatibility
                .compare(old = oldList, new = newList)
                .changes
                .single()
                .pointer shouldBe JsonPointer.of("value", "*")
            kindsOf(
                old = oldMap,
                new = newMap,
            ) shouldBe listOf(SchemaChangeKind.TypeChanged, SchemaChangeKind.MapKeyChanged)
        }

        test("lists constants that came and went") {
            kindsOf(old = property("enum: [a, b]"), new = property("enum: [b, c]")) shouldBe
                listOf(SchemaChangeKind.EnumValueRemoved, SchemaChangeKind.EnumValueAdded)
        }

        test("compares sealed subtypes by their discriminator") {
            val old = property(
                "oneOf:",
                "  - {type: object, properties: {type: {const: a}, size: {type: integer}}}",
                "  - {type: object, properties: {type: {const: b}}}",
            )
            val new = property(
                "oneOf:",
                "  - {type: object, properties: {type: {const: a}, size: {type: string}}}",
                "  - {type: object, properties: {type: {const: c}}}",
            )

            kindsOf(old = old, new = new) shouldBe listOf(
                SchemaChangeKind.SubtypeRemoved,
                SchemaChangeKind.SubtypeAdded,
                SchemaChangeKind.TypeChanged,
            )
        }

        test("follows references into the definitions once, also when they recur") {
            val old = schemaOf(
                linesOf(
                    $$"$ref: \"#/$defs/node\"",
                    $$"$defs:",
                    $$"  node: {type: object, properties: {next: {$ref: \"#/$defs/node\"}, name: {type: string}}}",
                ),
            )
            val new = schemaOf(
                linesOf(
                    $$"$ref: \"#/$defs/node\"",
                    $$"$defs:",
                    $$"  node: {type: object, properties: {next: {$ref: \"#/$defs/node\"}, name: {type: integer}}}",
                ),
            )

            SchemaCompatibility
                .compare(old = old, new = new)
                .changes
                .single()
                .pointer shouldBe JsonPointer.of("name")
            kindsOf(old = property($$"$ref: \"#/unknown\""), new = property($$"$ref: \"#/unknown\"")).shouldBeEmpty()
            kindsOf(old = property("true"), new = property(STRING)) shouldBe listOf(SchemaChangeKind.TypeChanged)
        }
    }

    context("constraints and hints") {
        test("tighten and loosen bounds, patterns, formats and divisors") {
            val old = property(
                INTEGER,
                "minimum: 1",
                "maximum: 10",
                "exclusiveMinimum: 0",
                "minLength: 2",
                "maxItems: 5",
                "pattern: a",
            )
            val new = property(
                INTEGER,
                "minimum: 2",
                "maximum: 20",
                "exclusiveMaximum: 30",
                "maxLength: 9",
                "minItems: 1",
                "format: email",
                "multipleOf: 2",
            )

            val changes = SchemaCompatibility.compare(old = old, new = new).changes
            changes.map { change -> change.keyword to change.kind } shouldBe listOf(
                "minimum" to SchemaChangeKind.ConstraintTightened,
                "exclusiveMinimum" to SchemaChangeKind.ConstraintLoosened,
                "minLength" to SchemaChangeKind.ConstraintLoosened,
                "minItems" to SchemaChangeKind.ConstraintTightened,
                "maximum" to SchemaChangeKind.ConstraintLoosened,
                "exclusiveMaximum" to SchemaChangeKind.ConstraintTightened,
                "maxLength" to SchemaChangeKind.ConstraintTightened,
                "maxItems" to SchemaChangeKind.ConstraintLoosened,
                "pattern" to SchemaChangeKind.ConstraintLoosened,
                "format" to SchemaChangeKind.ConstraintTightened,
                "multipleOf" to SchemaChangeKind.ConstraintTightened,
            )
        }

        test("note defaults, restarts and merges as compatible hints") {
            val old = property(STRING, "default: a", "x-konfig-requires-restart: true", "x-konfig-merge: append")
            val new = property(STRING, "default: b")

            val comparison = SchemaCompatibility.compare(old = old, new = new)

            comparison.changes.map { change -> change.kind } shouldBe listOf(
                SchemaChangeKind.RestartRemoved,
                SchemaChangeKind.MergeChanged,
                SchemaChangeKind.DefaultChanged,
            )
            comparison.compatibility shouldBe Compatibility.Compatible
            kindsOf(old = new, new = old).first() shouldBe SchemaChangeKind.RestartAdded
        }
    }

    context("bounds") {
        test("compares down to the deepest nesting and truncates beyond it") {
            val atLimit = SchemaCompatibility.compare(
                old = nested(ConfigurationLimits.MAX_SCHEMA_DEPTH),
                new = nested(ConfigurationLimits.MAX_SCHEMA_DEPTH),
            )
            val beyond = SchemaCompatibility.compare(
                old = nested(ConfigurationLimits.MAX_SCHEMA_DEPTH + 1),
                new = nested(ConfigurationLimits.MAX_SCHEMA_DEPTH + 1),
            )

            atLimit.isTruncated shouldBe false
            beyond.isTruncated shouldBe true
            beyond.compatibility shouldBe Compatibility.Breaking
        }

        test("lists changes up to the limit and truncates beyond it") {
            val names = (0..ConfigurationLimits.MAX_SCHEMA_CHANGES).map { index -> "  p$index: {type: string}" }
            val old = schemaOf((listOf(TYPE_OBJECT_TEXT, PROPERTIES_TEXT) + names).joinToString(separator = "\n"))
            val new = schemaOf(linesOf(TYPE_OBJECT_TEXT))

            val comparison = SchemaCompatibility.compare(old = old, new = new)

            comparison.changes.size shouldBe ConfigurationLimits.MAX_SCHEMA_CHANGES
            comparison.isTruncated shouldBe true
        }
    }

    context("a change") {
        test("is a value") {
            val change = SchemaChange(JsonPointer.ROOT, SchemaChangeKind.TypeChanged, "type")

            change shouldBe SchemaChange(JsonPointer.ROOT, SchemaChangeKind.TypeChanged, "type")
            change shouldNotBe SchemaChange(JsonPointer.ROOT, SchemaChangeKind.TypeWidened, "type")
            change shouldNotBe "type"
            change.hashCode() shouldBe SchemaChange(JsonPointer.ROOT, SchemaChangeKind.TypeChanged, "type").hashCode()
            change.toString() shouldBe "SchemaChange('', TypeChanged, type)"
        }
    }

    context("unusual schemas") {
        test("are compared without failing") {
            val anything = property("true")
            val map = property(TYPE_OBJECT_TEXT, "additionalProperties: {type: string}")
            val choice = property("anyOf: [{type: string}, {type: integer}]")
            val missing = property($$"$ref: \"#/$defs/missing\"")
            val untagged = property("oneOf: [{type: object}, true]")

            kindsOf(old = property(STRING), new = anything) shouldBe listOf(SchemaChangeKind.TypeWidened)
            kindsOf(old = map, new = property(TYPE_OBJECT_TEXT)).shouldBeEmpty()
            kindsOf(old = choice, new = choice).shouldBeEmpty()
            kindsOf(old = missing, new = missing).shouldBeEmpty()
            kindsOf(old = missing, new = property(STRING)) shouldBe listOf(SchemaChangeKind.TypeChanged)
            kindsOf(old = untagged, new = untagged).shouldBeEmpty()
        }
    }
})
