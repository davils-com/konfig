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

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.origin.ConfigScope
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Declares how [ConfigStore.open] opens a configuration: its scopes and profiles, its overrides, where it writes and
 * what happens to corrupt and newer resources.
 *
 * Without a scope, the configuration has the one scope [ConfigScope.User] with the resource `<id>.yaml`. The scopes
 * are read in the order they are declared, so a later one wins; the profiles of a scope are the resources
 * `<name>.<profile>.yaml` next to its resource. A builder is used once and is not safe to share between threads.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class OpeningBuilder internal constructor(private val id: String) : ValidatingBuilder<OpeningOptions>() {
    private val scopes: MutableList<ScopeOptions> = mutableListOf()
    private var coalescing: Coalescing? = null

    internal val activeProfiles: MutableList<String> = mutableListOf()

    internal val overrides: MutableMap<JsonPointer, String> = linkedMapOf()

    internal val includeSchemes: MutableSet<String> = linkedSetOf()

    internal var declaredOverrides: Int = 0
        private set

    /**
     * The prefix of the environment variables that override values, such as `APP` for `APP_DATABASE__HOST`, or `null`,
     * the default, to read none.
     *
     * @since 1.0.0
     */
    public var environmentPrefix: String? = null

    /**
     * The scope that [Config.update] writes to, or `null`, the default, for the last scope that is not read-only.
     *
     * @since 1.0.0
     */
    public var writeTo: ConfigScope? = null

    /**
     * Whether a written value that equals what lies beneath, such as a default, is removed from the text instead;
     * `true` by default.
     *
     * @since 1.0.0
     */
    public var isDefaultElided: Boolean = true

    /**
     * What happens to a corrupt resource; [OnCorrupt.Fail] by default.
     *
     * @since 1.0.0
     */
    public var onCorrupt: OnCorrupt = OnCorrupt.Fail

    /**
     * What happens to a resource of a newer version of the definition; [OnNewer.Fail] by default.
     *
     * @since 1.0.0
     */
    public var onNewer: OnNewer = OnNewer.Fail

    /**
     * Whether the configuration opens degraded instead of failing when one of its resources is not valid, corrupt or of
     * a newer version; `false` by default.
     *
     * A degraded configuration leaves out every scope it could write to and, when that is not enough, every scope but
     * the enforced ones, so that its value is made of the defaults and what is left. [Config.isDegraded] tells so, the
     * resources stay as they are, an update is refused and the configuration takes its resources up again once they are
     * valid. An enforced scope is never left out, and a storage that cannot be read still fails the opening.
     *
     * @since 2.1.0
     */
    public var isDegradedAllowed: Boolean = false

    override val subject: String get() = "opening"

    /**
     * Declares a scope and its main resource, at most [StoreLimits.MAX_SCOPES] and each scope once.
     *
     * @param scope the scope.
     * @param resource the name of the main resource, such as `user/server.yaml`.
     * @param block declares whether the scope is read-only and where the configuration lies in its resources.
     * @since 1.0.0
     */
    public fun scope(scope: ConfigScope, resource: String, block: ScopeBuilder.() -> Unit = {}) {
        collect(target = scopes, builder = ScopeBuilder(scope, resource), property = ::scopes, block = block)
    }

    /**
     * Activates profiles, lower-case kebab names such as `local`, at most [StoreLimits.MAX_PROFILES]; a later profile
     * wins over an earlier one.
     *
     * @param names the profiles.
     * @since 1.0.0
     */
    public fun profiles(vararg names: String) {
        checkOpen()
        activeProfiles += names
    }

    /**
     * Overrides the value at [pointer] with [value], read by the kind of its property like an environment variable,
     * at most [com.davils.konfig.core.ConfigurationLimits.MAX_OVERRIDES]; a later override of the same
     * pointer wins.
     *
     * @param pointer the place of the value.
     * @param value the value as text.
     * @since 1.0.0
     */
    public fun override(pointer: JsonPointer, value: String) {
        checkOpen()
        declaredOverrides += 1
        overrides[pointer] = value
    }

    /**
     * Allows includes of resources of [scheme], such as `system` for `system://shared/base.yaml`; includes of a
     * relative or absolute name within the storage are always allowed.
     *
     * @param scheme the scheme.
     * @since 1.0.0
     */
    public fun allowInclude(scheme: String) {
        checkOpen()
        includeSchemes += scheme
    }

    /**
     * Coalesces the writes of the configuration; see [CoalescingBuilder].
     *
     * @param block the declaration.
     * @since 1.0.0
     */
    public fun coalescing(block: CoalescingBuilder.() -> Unit = {}) {
        coalescing = nested(CoalescingBuilder(), ::coalescing, block)
    }

    override fun assemble(): OpeningOptions {
        val declared = scopes.toList().ifEmpty {
            listOf(ScopeBuilder(ConfigScope.User, "$id$EXTENSION").build())
        }
        return OpeningOptions(builder = this, scopes = declared, coalescing = coalescing)
    }

    private companion object {
        const val EXTENSION: String = ".yaml"
    }
}
