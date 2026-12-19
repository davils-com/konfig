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

package com.davils.konfig.store

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.katalog.core.path.Scheme
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.layer.ConfigLayers
import com.davils.konfig.core.origin.ConfigScope
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.collection.immutableSet
import com.davils.kore.core.naming.NameRule
import com.davils.kore.core.naming.nameRule
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

private val PROFILE: NameRule = nameRule {
    maxLength = ConfigurationLimits.MAX_NAME_LENGTH
    example = "local"
}

/**
 * The declaration of an [OpeningBuilder], validated before the configuration is opened.
 *
 * @property coalescing see [OpeningBuilder.coalescing], or `null` to write every update at once.
 * @since 1.0.0
 */
public class OpeningOptions internal constructor(
    builder: OpeningBuilder,
    scopes: List<ScopeOptions>,
    public val coalescing: Coalescing?,
) : Validatable {
    private val overrideCount: Int = builder.declaredOverrides

    /**
     * The scopes in the order they are read.
     *
     * @since 1.0.0
     */
    public val scopes: List<ScopeOptions> = scopes.immutableList()

    /**
     * The active profiles in the order they are read.
     *
     * @since 1.0.0
     */
    public val profiles: List<String> = builder.activeProfiles.immutableList()

    /**
     * See [OpeningBuilder.environmentPrefix].
     *
     * @since 1.0.0
     */
    public val environmentPrefix: String? = builder.environmentPrefix

    /**
     * The overrides by the pointer of their value; never shown by [toString].
     *
     * @since 1.0.0
     */
    public val overrides: Map<JsonPointer, String> = builder.overrides.immutableMap()

    /**
     * The scope [Config.update] writes to: [OpeningBuilder.writeTo], or else the last scope that is not read-only,
     * or `null` if every scope is read-only.
     *
     * @since 1.0.0
     */
    public val writeTo: ConfigScope? = builder.writeTo ?: scopes.lastOrNull { options -> !options.isReadOnly }?.scope

    /**
     * See [OpeningBuilder.isDefaultElided].
     *
     * @since 1.0.0
     */
    public val isDefaultElided: Boolean = builder.isDefaultElided

    /**
     * See [OpeningBuilder.onCorrupt].
     *
     * @since 1.0.0
     */
    public val onCorrupt: OnCorrupt = builder.onCorrupt

    /**
     * See [OpeningBuilder.onNewer].
     *
     * @since 1.0.0
     */
    public val onNewer: OnNewer = builder.onNewer

    /**
     * See [OpeningBuilder.isDegradedAllowed].
     *
     * @since 2.1.0
     */
    public val isDegradedAllowed: Boolean = builder.isDegradedAllowed

    /**
     * The schemes includes may name, see [OpeningBuilder.allowInclude].
     *
     * @since 1.0.0
     */
    public val includeSchemes: Set<String> = builder.includeSchemes.immutableSet()

    override fun ValidationScope.validate() {
        validateScopes()
        val prefix = environmentPrefix
        if (prefix != null && !ConfigLayers.isValidPrefix(prefix)) {
            fail(::environmentPrefix, "must be upper snake case", StoreViolationCodes.INVALID_PREFIX)
        }
        val isNamed = profiles.all(PROFILE::matches) && profiles.distinct().size == profiles.size
        if (!isNamed) fail(::profiles, "must be distinct lower-case kebab names", StoreViolationCodes.INVALID_PROFILE)
        if (profiles.size > StoreLimits.MAX_PROFILES) {
            fail(::profiles, "may hold at most ${StoreLimits.MAX_PROFILES} profiles", StoreViolationCodes.TOO_MANY)
        }
        if (overrideCount > ConfigurationLimits.MAX_OVERRIDES) {
            fail(
                ::overrides,
                "may hold at most ${ConfigurationLimits.MAX_OVERRIDES} overrides",
                StoreViolationCodes.TOO_MANY,
            )
        }
        if (!includeSchemes.all(Scheme::isValid)) {
            fail(::includeSchemes, "must be valid schemes", StoreViolationCodes.INVALID_SETTING)
        }
    }

    private fun ValidationScope.validateScopes() {
        if (scopes.size > StoreLimits.MAX_SCOPES) {
            fail(::scopes, "may hold at most ${StoreLimits.MAX_SCOPES} scopes", StoreViolationCodes.TOO_MANY)
        }
        val names = scopes.map(ScopeOptions::scope)
        if (names.distinct().size != names.size) {
            fail(
                ::scopes,
                "must declare each scope once",
                StoreViolationCodes.INVALID_SCOPE,
            )
        }
        val target = writeTo ?: return
        val declared = scopes.firstOrNull { options -> options.scope == target }
        if (declared == null || declared.isReadOnly) {
            fail(::writeTo, "must name a declared scope that is not read-only", StoreViolationCodes.INVALID_SCOPE)
        }
    }

    override fun toString(): String =
        "OpeningOptions(scopes=$scopes, profiles=$profiles, writeTo=${writeTo ?: "none"}, " +
            "overrides=${overrides.size}, onCorrupt=$onCorrupt, onNewer=$onNewer)"
}
