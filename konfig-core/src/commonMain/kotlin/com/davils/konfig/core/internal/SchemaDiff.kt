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

import com.davils.kaml.core.node.boolean
import com.davils.kaml.core.node.string
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kaml.schema.model.JsonSchemaNode
import com.davils.kaml.schema.model.JsonSchemaObject
import com.davils.kaml.schema.model.JsonSchemaType
import com.davils.kaml.schema.model.jsonSchema
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.compatibility.SchemaChange
import com.davils.konfig.core.compatibility.SchemaChangeKind

private const val ANY_TOKEN: String = "*"

private const val DEFS_PREFIX: String = $$"#/$defs/"

private const val TYPE: String = "type"

private val ANY: JsonSchemaObject = jsonSchema { }

internal class SchemaDiff(private val oldRoot: JsonSchemaObject, private val newRoot: JsonSchemaObject) {
    val changes: MutableList<SchemaChange> = mutableListOf()

    var isTruncated: Boolean = false
        private set

    private val visited: MutableSet<Pair<String?, String?>> = mutableSetOf()

    fun run() {
        compare(old = oldRoot, new = newRoot, tokens = emptyList(), depth = 0)
    }

    private fun compare(old: JsonSchemaNode?, new: JsonSchemaNode?, tokens: List<String>, depth: Int) {
        if (depth > ConfigurationLimits.MAX_SCHEMA_DEPTH) {
            isTruncated = true
            return
        }
        val oldObject = old as? JsonSchemaObject ?: ANY
        val newObject = new as? JsonSchemaObject ?: ANY
        flags(old = oldObject, new = newObject, tokens = tokens)
        val oldInner = nonNull(oldObject)
        val newInner = nonNull(newObject)
        if (oldInner !== oldObject && newInner === newObject) add(tokens, SchemaChangeKind.TypeChanged, TYPE)
        if (oldInner === oldObject && newInner !== newObject) add(tokens, SchemaChangeKind.TypeWidened, TYPE)
        val references = oldInner.ref to newInner.ref
        val isReferenced = references.first != null || references.second != null
        if (isReferenced && !visited.add(references)) return
        resolved(
            old = defined(schema = oldInner, root = oldRoot),
            new = defined(schema = newInner, root = newRoot),
            tokens = tokens,
            depth = depth,
        )
    }

    private fun resolved(old: JsonSchemaObject, new: JsonSchemaObject, tokens: List<String>, depth: Int) {
        val oldShape = shapeOf(old)
        val newShape = shapeOf(new)
        if (oldShape != newShape) {
            shapeChanged(old, new, tokens)
            return
        }
        when (oldShape) {
            Shape.Sealed -> sealed(old = old, new = new, tokens = tokens, depth = depth)
            Shape.Enum -> enums(old, new, tokens)
            Shape.Object -> objects(old = old, new = new, tokens = tokens, depth = depth)
            Shape.Array -> compare(old = old.items, new = new.items, tokens = tokens + ANY_TOKEN, depth = depth + 1)
            Shape.Scalar -> scalars(old, new, tokens)
            Shape.Any -> Unit
        }
        constraints(old, new, tokens)
    }

    private fun flags(old: JsonSchemaObject, new: JsonSchemaObject, tokens: List<String>) {
        val isOldSecret = isSet(old, SchemaKeywords.SECRET)
        val isNewSecret = isSet(new, SchemaKeywords.SECRET)
        if (isOldSecret && !isNewSecret) add(tokens, SchemaChangeKind.NoLongerSecret, SchemaKeywords.SECRET)
        if (!isOldSecret && isNewSecret) add(tokens, SchemaChangeKind.BecameSecret, SchemaKeywords.SECRET)
        val isOldRestart = isSet(old, SchemaKeywords.RESTART)
        val isNewRestart = isSet(new, SchemaKeywords.RESTART)
        if (!isOldRestart && isNewRestart) add(tokens, SchemaChangeKind.RestartAdded, SchemaKeywords.RESTART)
        if (isOldRestart && !isNewRestart) add(tokens, SchemaChangeKind.RestartRemoved, SchemaKeywords.RESTART)
        if (old.extensions[SchemaKeywords.MERGE] != new.extensions[SchemaKeywords.MERGE]) {
            add(tokens, SchemaChangeKind.MergeChanged, SchemaKeywords.MERGE)
        }
        if (old.default != new.default) add(tokens, SchemaChangeKind.DefaultChanged, "default")
    }

    private fun shapeChanged(old: JsonSchemaObject, new: JsonSchemaObject, tokens: List<String>) {
        val oldShape = shapeOf(old)
        val newShape = shapeOf(new)
        val isEnumToText = oldShape == Shape.Enum && newShape == Shape.Scalar && JsonSchemaType.String in new.types
        val isWidened = newShape == Shape.Any || isEnumToText
        val kind = SchemaChangeKind.TypeWidened.takeIf { isWidened } ?: SchemaChangeKind.TypeChanged
        add(tokens, kind, TYPE)
    }

    private fun scalars(old: JsonSchemaObject, new: JsonSchemaObject, tokens: List<String>) {
        if (old.types.toSet() == new.types.toSet()) return
        val isCovered = old.types.all { type -> covers(new.types, type) }
        val kind = SchemaChangeKind.TypeWidened.takeIf { isCovered } ?: SchemaChangeKind.TypeChanged
        add(tokens, kind, TYPE)
    }

    private fun covers(types: List<JsonSchemaType>, type: JsonSchemaType): Boolean {
        val isNumber = type == JsonSchemaType.Integer && JsonSchemaType.Number in types
        return type in types || isNumber
    }

    private fun enums(old: JsonSchemaObject, new: JsonSchemaObject, tokens: List<String>) {
        val oldValues = old.enum.orEmpty()
        val newValues = new.enum.orEmpty()
        oldValues.filterNot { value -> value in newValues }.forEach { _ ->
            add(tokens, SchemaChangeKind.EnumValueRemoved, ENUM)
        }
        newValues.filterNot { value -> value in oldValues }.forEach { _ ->
            add(tokens, SchemaChangeKind.EnumValueAdded, ENUM)
        }
    }

    private fun objects(old: JsonSchemaObject, new: JsonSchemaObject, tokens: List<String>, depth: Int) {
        val names = (old.properties.keys + new.properties.keys).distinct()
        names.forEach { name ->
            val child = tokens + name
            val isOld = name in old.properties
            val isNew = name in new.properties
            if (isOld && !isNew) add(child, SchemaChangeKind.PropertyRemoved, PROPERTIES)
            if (!isOld && isNew && name !in new.required) add(child, SchemaChangeKind.PropertyAdded, PROPERTIES)
            if (isOld && isNew) {
                compare(
                    old = old.properties[name],
                    new = new.properties[name],
                    tokens = child,
                    depth = depth + 1,
                )
            }
        }
        new.required.filterNot { name -> name in old.required }.forEach { name ->
            add(tokens + name, SchemaChangeKind.RequiredAdded, REQUIRED)
        }
        old.required.filterNot { name -> name in new.required }.forEach { name ->
            add(tokens + name, SchemaChangeKind.RequiredRemoved, REQUIRED)
        }
        val oldValues = old.additionalProperties
        val newValues = new.additionalProperties
        if (oldValues != null && newValues != null) {
            compare(
                old = oldValues,
                new = newValues,
                tokens = tokens + ANY_TOKEN,
                depth = depth + 1,
            )
        }
        val oldKeys = old.propertyNames?.toYaml()
        val newKeys = new.propertyNames?.toYaml()
        if (oldKeys != newKeys) add(tokens, SchemaChangeKind.MapKeyChanged, "propertyNames")
    }

    private fun sealed(old: JsonSchemaObject, new: JsonSchemaObject, tokens: List<String>, depth: Int) {
        val oldVariants = variantsOf(old)
        val newVariants = variantsOf(new)
        oldVariants.keys.filterNot { name -> name in newVariants }.forEach { _ ->
            add(tokens, SchemaChangeKind.SubtypeRemoved, ONE_OF)
        }
        newVariants.keys.filterNot { name -> name in oldVariants }.forEach { _ ->
            add(tokens, SchemaChangeKind.SubtypeAdded, ONE_OF)
        }
        oldVariants.filterKeys { name -> name in newVariants }.forEach { [name, variant] ->
            resolved(old = variant, new = newVariants.getValue(name), tokens = tokens, depth = depth + 1)
        }
    }

    private fun variantsOf(sealed: JsonSchemaObject): Map<String, JsonSchemaObject> {
        val variants = sealed.oneOf.filterIsInstance<JsonSchemaObject>()
        return variants.associateBy { variant -> discriminatorOf(variant) }
    }

    private fun discriminatorOf(variant: JsonSchemaObject): String {
        val objects = variant.properties.values.filterIsInstance<JsonSchemaObject>()
        val constants = objects.mapNotNull(JsonSchemaObject::const)
        val constant = constants.firstOrNull()
        return constant.string().orEmpty()
    }

    private fun constraints(old: JsonSchemaObject, new: JsonSchemaObject, tokens: List<String>) {
        lower(tokens = tokens, keyword = "minimum", old = old.minimum, new = new.minimum)
        lower(tokens = tokens, keyword = "exclusiveMinimum", old = old.exclusiveMinimum, new = new.exclusiveMinimum)
        lower(tokens = tokens, keyword = "minLength", old = old.minLength, new = new.minLength)
        lower(tokens = tokens, keyword = "minItems", old = old.minItems, new = new.minItems)
        upper(tokens = tokens, keyword = "maximum", old = old.maximum, new = new.maximum)
        upper(tokens = tokens, keyword = "exclusiveMaximum", old = old.exclusiveMaximum, new = new.exclusiveMaximum)
        upper(tokens = tokens, keyword = "maxLength", old = old.maxLength, new = new.maxLength)
        upper(tokens = tokens, keyword = "maxItems", old = old.maxItems, new = new.maxItems)
        exact(tokens = tokens, keyword = "pattern", old = old.pattern, new = new.pattern)
        exact(tokens = tokens, keyword = "format", old = old.format, new = new.format)
        exact(tokens = tokens, keyword = "multipleOf", old = old.multipleOf, new = new.multipleOf)
    }

    private fun <T : Comparable<T>> lower(tokens: List<String>, keyword: String, old: T?, new: T?) {
        val isTightened = new != null && (old == null || new > old)
        val isLoosened = old != null && (new == null || new < old)
        bounded(tokens = tokens, keyword = keyword, isTightened = isTightened, isLoosened = isLoosened)
    }

    private fun <T : Comparable<T>> upper(tokens: List<String>, keyword: String, old: T?, new: T?) {
        val isTightened = new != null && (old == null || new < old)
        val isLoosened = old != null && (new == null || new > old)
        bounded(tokens = tokens, keyword = keyword, isTightened = isTightened, isLoosened = isLoosened)
    }

    private fun exact(tokens: List<String>, keyword: String, old: Any?, new: Any?) {
        val isChanged = old != new
        bounded(
            tokens = tokens,
            keyword = keyword,
            isTightened = isChanged && new != null,
            isLoosened = isChanged && new == null,
        )
    }

    private fun bounded(tokens: List<String>, keyword: String, isTightened: Boolean, isLoosened: Boolean) {
        if (isTightened) add(tokens, SchemaChangeKind.ConstraintTightened, keyword)
        if (isLoosened) add(tokens, SchemaChangeKind.ConstraintLoosened, keyword)
    }

    private fun add(tokens: List<String>, kind: SchemaChangeKind, keyword: String) {
        if (changes.size >= ConfigurationLimits.MAX_SCHEMA_CHANGES) {
            isTruncated = true
            return
        }
        changes += SchemaChange(JsonPointer.of(tokens), kind, keyword)
    }

    private fun isSet(schema: JsonSchemaObject, keyword: String): Boolean = schema.extensions[keyword].boolean() == true

    private fun nonNull(schema: JsonSchemaObject): JsonSchemaObject {
        val branches = schema.anyOf.filterIsInstance<JsonSchemaObject>()
        val isNullable = branches.size == 2 && branches.any { branch -> branch.types == listOf(JsonSchemaType.Null) }
        val inner = branches.firstOrNull { branch -> branch.types != listOf(JsonSchemaType.Null) }
        return inner?.takeIf { isNullable } ?: schema
    }

    private fun defined(schema: JsonSchemaObject, root: JsonSchemaObject): JsonSchemaObject {
        val name = schema.ref?.takeIf { reference -> reference.startsWith(DEFS_PREFIX) } ?: return schema
        return root.defs[name.removePrefix(DEFS_PREFIX)] as? JsonSchemaObject ?: schema
    }

    private fun shapeOf(schema: JsonSchemaObject): Shape {
        val types = schema.types
        val shape = Shape.Object.takeIf { JsonSchemaType.Object in types }
            ?: Shape.Array.takeIf { JsonSchemaType.Array in types }
            ?: Shape.Scalar.takeIf { types.isNotEmpty() }
        return Shape.Sealed.takeIf { schema.oneOf.isNotEmpty() }
            ?: Shape.Enum.takeIf { schema.enum != null }
            ?: shape
            ?: Shape.Any
    }

    private enum class Shape {
        Sealed,
        Enum,
        Object,
        Array,
        Scalar,
        Any,
    }

    private companion object {
        const val ENUM: String = "enum"

        const val PROPERTIES: String = "properties"

        const val REQUIRED: String = "required"

        const val ONE_OF: String = "oneOf"
    }
}
