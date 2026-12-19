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
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

/**
 * One scope of an opening, declared with [ScopeBuilder].
 *
 * @property scope the scope.
 * @property resource the name of the main resource of the scope, such as `user/server.yaml`.
 * @property isReadOnly see [ScopeBuilder.isReadOnly]; `true` for an enforced scope.
 * @property isEnforced see [ScopeBuilder.isEnforced].
 * @property at see [ScopeBuilder.at].
 * @since 1.0.0
 */
public class ScopeOptions internal constructor(
    public val scope: ConfigScope,
    public val resource: String,
    public val isReadOnly: Boolean,
    public val isEnforced: Boolean,
    public val at: JsonPointer,
) : Validatable {
    private val facts: List<Any> get() = listOf(scope, resource, isReadOnly, isEnforced, at)

    override fun ValidationScope.validate() {
        if (!Resource.isValid(ResourceArea.Config, resource)) {
            fail(::resource, "is no name of a resource", StoreViolationCodes.INVALID_RESOURCE)
        }
        if (at.text.length > MAX_POINTER_LENGTH) {
            fail(::at, "must be at most $MAX_POINTER_LENGTH characters long", StoreViolationCodes.INVALID_POINTER)
        }
    }

    override fun equals(other: Any?): Boolean = other is ScopeOptions && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String = "ScopeOptions($scope, ${SafeText.quoted(
        resource,
    )}, isReadOnly=$isReadOnly, isEnforced=$isEnforced, at='$at')"

    private companion object {
        const val MAX_POINTER_LENGTH: Int = 1_024
    }
}
