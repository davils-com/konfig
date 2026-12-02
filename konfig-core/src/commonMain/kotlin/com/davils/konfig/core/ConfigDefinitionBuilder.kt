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

package com.davils.konfig.core

import com.davils.konfig.core.migration.Migration
import com.davils.konfig.core.migration.MigrationBuilder
import com.davils.konfig.core.policy.ConfigLimits
import com.davils.konfig.core.policy.ConfigLimitsBuilder
import com.davils.konfig.core.policy.ConfigPolicies
import com.davils.konfig.core.policy.ConfigPoliciesBuilder
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.validation.ValidationScope
import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer

/**
 * Declares a [ConfigDefinition] inside [configuration]: its version, its migrations, its policies, its limits and
 * how a value is validated.
 *
 * A builder is used once and is not safe to share between threads.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ConfigDefinitionBuilder<T> internal constructor(
    private val id: String,
    private val serializer: KSerializer<T>,
) : ValidatingBuilder<ConfigDefinition<T>>() {
    private val migrations: MutableList<Migration> = mutableListOf()

    private var policies: ConfigPolicies = ConfigPolicies.Default

    private var limits: ConfigLimits = ConfigLimits.Default

    private var validation: (ValidationScope.(T) -> Unit)? = null

    override val subject: String get() = "configuration"

    /**
     * The current version of the model, from 1 to [ConfigurationLimits.MAX_VERSION]; 1 by default. Raising it needs
     * a migration from the previous version.
     *
     * @since 1.0.0
     */
    public var version: Int = 1

    /**
     * The version of a text without `$version`, between the oldest version and [version]; `null`, the default,
     * takes [version].
     *
     * @since 1.0.0
     */
    public var unversioned: Int? = null

    /**
     * Declares the migration from version [from] to `from + 1` as edits of the tree of a text.
     *
     * ```kotlin
     * migration(from = 1) {
     *     up { rename(JsonPointer.of("host"), "address") }
     *     down { rename(JsonPointer.of("address"), "host") }
     * }
     * ```
     *
     * @param from the version a text has before the migration.
     * @param block declares the steps.
     * @since 1.0.0
     */
    public fun migration(from: Int, block: MigrationBuilder.() -> Unit) {
        collect(target = migrations, builder = MigrationBuilder(from), property = ::migrations, block = block)
    }

    /**
     * Declares the migration from version [from] to `from + 1` as a change of the typed value: a text is read as
     * [old], changed with [up] and written as [new]. Keys that [old] does not know are kept where the new tree has
     * room for them, so an unknown key survives the migration.
     *
     * @param Old the model of version [from].
     * @param New the model of version `from + 1`.
     * @param from the version a text has before the migration.
     * @param old the serializer of the model of version [from].
     * @param new the serializer of the model of version `from + 1`.
     * @param down the way back, or `null` if a text cannot be downgraded across this migration.
     * @param up the change of the value.
     * @since 1.0.0
     */
    public fun <Old, New> migrate(
        from: Int,
        old: KSerializer<Old>,
        new: KSerializer<New>,
        down: ((New) -> Old)? = null,
        up: (Old) -> New,
    ) {
        collect(target = migrations, builder = MigrationBuilder(from), property = ::migrations) {
            typed(old = old, new = new, up = up, down = down)
        }
    }

    /**
     * Declares the migration from version [from] to `from + 1` as a change of the typed value, with the
     * serializers of [Old] and [New]; see the overload with serializers.
     *
     * @param Old the model of version [from].
     * @param New the model of version `from + 1`.
     * @param from the version a text has before the migration.
     * @param down the way back, or `null` if a text cannot be downgraded across this migration.
     * @param up the change of the value.
     * @since 1.0.0
     */
    public inline fun <reified Old, reified New> migrate(
        from: Int,
        noinline down: ((New) -> Old)? = null,
        noinline up: (Old) -> New,
    ) {
        migrate(from = from, old = serializer<Old>(), new = serializer<New>(), down = down, up = up)
    }

    /**
     * Declares the policies.
     *
     * @param block declares them.
     * @since 1.0.0
     */
    public fun policies(block: ConfigPoliciesBuilder.() -> Unit) {
        nested(ConfigPoliciesBuilder(), ::policies, block)?.let { built -> policies = built }
    }

    /**
     * Declares the limits.
     *
     * @param block declares them.
     * @since 1.0.0
     */
    public fun limits(block: ConfigLimitsBuilder.() -> Unit) {
        nested(ConfigLimitsBuilder(), ::limits, block)?.let { built -> limits = built }
    }

    /**
     * Declares how a decoded value is validated; a violation of severity error rejects the configuration. For a
     * model that is [com.davils.kore.core.validation.Validatable], [validated] does this with its own rules.
     *
     * @param check the validation of the value.
     * @since 1.0.0
     */
    public fun validation(check: ValidationScope.(T) -> Unit) {
        checkOpen()
        validation = check
    }

    override fun assemble(): ConfigDefinition<T> = ConfigDefinition(
        id = id,
        serializer = serializer,
        version = version,
        unversioned = unversioned,
        steps = migrations,
        policies = policies,
        limits = limits,
        validation = validation,
    )
}
