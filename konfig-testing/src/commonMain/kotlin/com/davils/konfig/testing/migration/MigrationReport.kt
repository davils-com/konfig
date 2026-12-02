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

package com.davils.konfig.testing.migration

import com.davils.konfig.testing.TestingLimits
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * The result of a migration contract: every failure it found, in the order of the checks.
 *
 * @property id the id of the definition.
 * @property version the current version of the definition.
 * @property samples how many samples were checked.
 * @property omitted how many failures beyond [TestingLimits.MAX_FAILURES] were found but not kept.
 * @since 1.0.0
 */
public class MigrationReport internal constructor(
    public val id: String,
    public val version: Int,
    public val samples: Int,
    failures: List<MigrationFailure>,
    public val omitted: Int,
) {
    /**
     * The failures, at most [TestingLimits.MAX_FAILURES].
     *
     * @since 1.0.0
     */
    public val failures: List<MigrationFailure> = failures.immutableList()

    /**
     * Whether the definition honours the contract: no check failed.
     *
     * @since 1.0.0
     */
    public val isPassed: Boolean get() = failures.isEmpty()

    private val facts: List<Any> get() = listOf(id, version, samples, failures, omitted)

    /**
     * Tells whether [other] is the same report.
     *
     * @param other the other value.
     * @return `true` if both are equal in every property.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is MigrationReport && facts == other.facts

    /**
     * Returns a hash of the report.
     *
     * @return the hash.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Returns the definition and the counts, without the failures.
     *
     * @return the report.
     * @since 1.0.0
     */
    override fun toString(): String =
        "MigrationReport($id, version=$version, samples=$samples, failures=${failures.size + omitted})"
}
