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

package com.davils.konfig.catalog

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * Why a `versions.lock` could not be read. A lock with a problem refuses the whole [ExportPlan], because a version
 * it should have frozen could otherwise slip through.
 *
 * @property line the line of the problem, from 1, or 0 for the whole text.
 * @property code the stable code, one of the `LOCK_*` codes of [CatalogViolationCodes].
 * @property message a constant sentence; it never shows the text of the lock.
 * @since 1.0.0
 */
public class LockProblem internal constructor(
    public val line: Int,
    public val code: ViolationCode,
    public val message: String,
) {
    private val facts: List<Any> get() = listOf(line, code, message)

    override fun equals(other: Any?): Boolean = other is LockProblem && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String = "LockProblem(line=$line, $code)"
}
