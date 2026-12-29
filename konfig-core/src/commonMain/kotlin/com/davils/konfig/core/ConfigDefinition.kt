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

@file:OptIn(DavilsInternal::class)

package com.davils.konfig.core

import com.davils.kaml.core.Yaml
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.yaml
import com.davils.kaml.document.merge.YamlDeletion
import com.davils.kaml.document.merge.YamlMergeOptions
import com.davils.kaml.document.merge.yamlMergeOptions
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kaml.schema.model.JsonSchemaObject
import com.davils.kaml.serialization.YamlFormat
import com.davils.konfig.core.internal.DerivedSchema
import com.davils.konfig.core.internal.Formats
import com.davils.konfig.core.internal.NodePaths
import com.davils.konfig.core.internal.SchemaCheck
import com.davils.konfig.core.internal.SchemaDerivation
import com.davils.konfig.core.internal.SchemaValidation
import com.davils.konfig.core.internal.ShapeCatalog
import com.davils.konfig.core.internal.ShapeWalk
import com.davils.konfig.core.internal.Shapes
import com.davils.konfig.core.migration.Migration
import com.davils.konfig.core.migration.MigrationChain
import com.davils.konfig.core.policy.ConfigLimits
import com.davils.konfig.core.policy.ConfigPolicies
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.failure.isolated
import com.davils.kore.core.naming.NameRule
import com.davils.kore.core.naming.nameRule
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.validate
import com.davils.kore.core.validation.violation.Violation
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.StructureKind

private val ID: NameRule = nameRule {
    maxLength = ConfigurationLimits.MAX_ID_LENGTH
    example = "server"
}

/**
 * A configuration: its id, its model, its version with the migrations that lead to it, its policies and its
 * limits, created by [configuration].
 *
 * A definition is immutable and safe to share. It does no I/O; documents, resolvers and planners use it to read,
 * merge, validate and write the texts a store hands over.
 *
 * @param T the type of the model.
 * @property id see [configuration].
 * @property serializer the serializer of the model.
 * @property version see [ConfigDefinitionBuilder.version].
 * @param unversioned the version a text without a version has, or `null` for the current one.
 * @param steps the migrations that lead to the current version.
 * @property policies how unknown keys, secrets in plain text and rejected configurations are treated.
 * @property limits the limits of the texts, includes and overrides.
 * @param validation the rules of the application for the value, or `null` for none.
 * @since 1.0.0
 */
public class ConfigDefinition<T> internal constructor(
    public val id: String,
    public val serializer: KSerializer<T>,
    public val version: Int,
    unversioned: Int?,
    steps: List<Migration>,
    public val policies: ConfigPolicies,
    public val limits: ConfigLimits,
    private val validation: (ValidationScope.(T) -> Unit)?,
) : Validatable {
    private val steps: List<Migration> = steps.immutableList()

    private val catalog: ShapeCatalog by lazy { ShapeCatalog(serializer.descriptor) }

    internal val format: YamlFormat by lazy { Formats.masked(limits.yaml) }

    internal val revealing: YamlFormat by lazy { Formats.revealing(limits.yaml) }

    internal val yaml: Yaml by lazy { yaml { limits = this@ConfigDefinition.limits.yaml } }

    internal val walk: ShapeWalk by lazy { ShapeWalk(serializer.descriptor, format.configuration.classDiscriminator) }

    internal val mergeOptions: YamlMergeOptions by lazy {
        val merges = catalog.sequenceMerges
        yamlMergeOptions {
            deletion = YamlDeletion.Tag
            merges.forEach { [pattern, merge] -> sequences(pattern, merge) }
        }
    }

    private val derivation: Result<DerivedSchema> by lazy { isolated { SchemaDerivation.derive(this) } }

    /**
     * The JSON Schema (draft 2020-12) of the model, derived with the format of the definition: every property as
     * kaml-schema derives it, the defaults of the model as `default` of the properties of the root class, and the
     * keywords `x-konfig-secret` for a property that holds secrets, `x-konfig-requires-restart` for one marked with
     * [com.davils.konfig.core.restart.RequiresRestart] and `x-konfig-merge` for one that merges by key or
     * by appending. A definition whose schema cannot be derived is refused when it is built.
     *
     * @since 1.0.0
     */
    public val schema: JsonSchemaObject get() = derivation.getOrThrow().model

    internal val schemaCheck: SchemaCheck by lazy { SchemaValidation(derivation.getOrThrow().compiled, walk) }

    /**
     * The version of a text without `$version`; see [ConfigDefinitionBuilder.unversioned].
     *
     * @since 1.0.0
     */
    public val unversioned: Int = unversioned ?: version

    /**
     * The migrations from the oldest version to [version].
     *
     * @since 1.0.0
     */
    public val migrations: MigrationChain by lazy { MigrationChain(this.steps, version, revealing) }

    /**
     * The properties of the model without a default, which a text or the defaults of the application must set.
     *
     * @since 1.0.0
     */
    public val required: List<JsonPointer> get() = catalog.required

    /**
     * The properties whose environment variables collide with those of another property, or cannot be written
     * as one; they are never read from the environment. The validation of the definition warns about each.
     *
     * @since 1.0.0
     */
    public val environmentCollisions: List<JsonPointer> get() = catalog.collisions

    /**
     * Returns whether a value of the model may hold a [com.davils.konfig.core.secret.Secret]: whether any property,
     * item of a list, value of a map or subclass of a sealed class, at any depth, is a secret. A property whose type
     * Konfig cannot look into, such as a contextual or an open polymorphic one, counts as holding secrets, so that
     * a caller that keeps secrets out of a configuration fails closed.
     *
     * An application uses it to refuse a model for values that a control plane pushes, which never set a secret.
     *
     * @return `true` if a value may hold a secret.
     * @since 1.1.0
     */
    public fun containsSecrets(): Boolean = catalog.hasSecrets

    /**
     * Returns [schema] with the `default` of every property of the root class taken from [defaults], the defaults
     * the application hands to a resolver or a store, instead of from the model; every secret shows
     * `SafeText.REDACTED`. For defaults equal to those of the model it equals [schema]. If [defaults] cannot be
     * written as YAML, the properties carry no `default`; this function never throws.
     *
     * @param defaults the defaults of the application.
     * @return the schema with these defaults.
     * @since 1.0.0
     */
    public fun schemaFor(defaults: T): JsonSchemaObject {
        val node = isolated { format.encodeToNode(serializer, defaults) }.getOrNull() ?: NodePaths.EMPTY
        return isolated { SchemaDerivation.modelOf(this, node) }.getOrNull() ?: schema
    }

    internal fun encoded(value: T): YamlNode = revealing.encodeToNode(serializer, value)

    internal fun encodedOrNull(value: T): YamlNode? = isolated { encoded(value) }.getOrNull()

    internal fun violationsOf(value: T): List<Violation> {
        val check = validation ?: return emptyList()
        val subject = object : Validatable {
            override fun ValidationScope.validate() {
                check(value)
            }
        }
        return subject.validate(id).violations
    }

    override fun ValidationScope.validate() {
        if (!ID.matches(id)) {
            fail(::id, "must be a lower-case kebab name such as server", ConfigurationViolationCodes.INVALID_ID)
        }
        if (Shapes.unwrapped(serializer.descriptor).kind != StructureKind.CLASS) {
            fail(
                ::serializer,
                "must describe a class, because a text holds a mapping",
                ConfigurationViolationCodes.INVALID_ROOT,
            )
        }
        validateVersions()
        catalog.unsafeComments.forEach { pointer ->
            fail(
                ::serializer,
                "has a comment at ${SafeText.quoted(pointer.text)} that YAML cannot carry or that hides text",
                ConfigurationViolationCodes.INVALID_COMMENT,
            )
        }
        if (derivation.isFailure) {
            fail(
                ::schema,
                "cannot be derived and compiled within the limits of a schema",
                ConfigurationViolationCodes.INVALID_SCHEMA,
            )
        }
        catalog.collisions.forEach { pointer ->
            warn(
                ::environmentCollisions,
                "${SafeText.quoted(pointer.text)} shares its environment variable with another property",
                ConfigurationViolationCodes.ENVIRONMENT_COLLISION,
            )
        }
    }

    private fun ValidationScope.validateVersions() {
        if (version !in 1..ConfigurationLimits.MAX_VERSION) {
            fail(
                ::version,
                "must lie between 1 and ${ConfigurationLimits.MAX_VERSION}, but was $version",
                ConfigurationViolationCodes.INVALID_VERSION,
            )
        }
        val origins = steps.map(Migration::from).sorted()
        val oldest = origins.firstOrNull() ?: version
        val expected = (oldest until version).toList()
        if (steps.size > ConfigurationLimits.MAX_MIGRATION_STEPS || origins != expected) {
            val message = "must lead from version $oldest to $version one step at a time, " +
                "with at most ${ConfigurationLimits.MAX_MIGRATION_STEPS} steps"
            fail(::migrations, message, ConfigurationViolationCodes.INVALID_MIGRATION)
        }
        if (unversioned !in oldest..version) {
            fail(
                ::unversioned,
                "must lie between $oldest and $version",
                ConfigurationViolationCodes.INVALID_VERSION,
            )
        }
    }

    override fun toString(): String = "ConfigDefinition(id=$id, version=$version)"
}
