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
 * Declares one scope of an opening: whether it can be written and where the configuration lies in its resource.
 *
 * @property scope the scope.
 * @property resource the main resource of the scope, such as `user/server.yaml`.
 * @since 1.0.0
 */
@DavilsDsl
public class ScopeBuilder internal constructor(public val scope: ConfigScope, public val resource: String) :
    ValidatingBuilder<ScopeOptions>() {
    /**
     * Whether the store never writes the resources of the scope; `false` by default.
     *
     * @since 1.0.0
     */
    public var isReadOnly: Boolean = false

    /**
     * Whether an administrator enforces the values of the scope; `false` by default. They win over every other scope,
     * the environment and the overrides, whatever the order of the scopes is, and a change of one is refused with
     * [com.davils.konfig.core.ConfigurationViolationCodes.ENFORCED]. The store never writes, repairs or moves the
     * resources of an enforced scope, so a resource of it that is not valid fails the opening whatever the policies
     * say.
     *
     * Whether the user of the application can change the resources is up to the permissions of the storage.
     *
     * @since 2.1.0
     */
    public var isEnforced: Boolean = false

    /**
     * Where the configuration lies in each resource of the scope, a pointer of mapping keys such as `/window` for a
     * resource `ui.yaml` that holds the configurations `window` and `editor`; the root by default. Every
     * configuration of such a resource keeps its own `$version` in its part, and a write changes only its part,
     * under the lock of the resource.
     *
     * @since 1.0.0
     */
    public var at: JsonPointer = JsonPointer.ROOT

    override val subject: String get() = "scope"

    override fun assemble(): ScopeOptions = ScopeOptions(
        scope = scope,
        resource = resource,
        isReadOnly = isReadOnly || isEnforced,
        isEnforced = isEnforced,
        at = at,
    )
}
