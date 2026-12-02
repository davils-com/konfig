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

import com.davils.konfig.catalog.CatalogDecision
import com.davils.konfig.catalog.CatalogRefusal
import com.davils.konfig.catalog.LockProblem
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.text.SafeText

/**
 * The result of the frozen-version contract of a catalog or a definition against the checked-in catalog: the problems
 * of the checked-in `versions.lock`, the refused decisions of the plan of the catalog and the versions that are not
 * frozen yet.
 *
 * A released version is frozen: the plan of the catalog refuses a definition whose released schema was changed
 * without a new version, whose new version has no migration from the highest frozen one or whose schema changed in a
 * breaking way, see [com.davils.konfig.catalog.RefusalReason].
 *
 * @property isLockRequired whether a current version that the lock does not hold yet fails the contract.
 * @since 1.0.0
 */
public class FrozenReport internal constructor(
    problems: List<LockProblem>,
    refused: List<CatalogDecision.Refused>,
    unfrozen: List<CatalogDecision.Accepted>,
    public val isLockRequired: Boolean,
) {
    /**
     * The problems of the checked-in lock; a lock with a problem refuses every decision.
     *
     * @since 1.0.0
     */
    public val problems: List<LockProblem> = problems.immutableList()

    /**
     * The refused decisions, by id.
     *
     * @since 1.0.0
     */
    public val refused: List<CatalogDecision.Refused> = refused.immutableList()

    /**
     * The accepted decisions whose current version the lock does not hold yet, by id: new definitions and new
     * versions that the next export freezes.
     *
     * @since 1.0.0
     */
    public val unfrozen: List<CatalogDecision.Accepted> = unfrozen.immutableList()

    /**
     * Whether the contract holds: the lock has no problem, no decision is refused and, if [isLockRequired], every
     * current version is frozen.
     *
     * @since 1.0.0
     */
    public val isPassed: Boolean
        get() = problems.isEmpty() && refused.isEmpty() && (!isLockRequired || unfrozen.isEmpty())

    private val facts: List<Any> get() = listOf(problems, refused, unfrozen, isLockRequired)

    /**
     * Returns every failure as one line, with ids and pointers escaped.
     *
     * @return the lines, empty if the contract holds.
     * @since 1.0.0
     */
    public fun lines(): List<String> {
        val lockLines = problems.map { problem ->
            "versions.lock line ${problem.line} (${problem.code}): ${problem.message}"
        }
        val refusalLines = refused.flatMap { decision ->
            decision.refusals.map { refusal ->
                lineOf(
                    decision,
                    refusal,
                )
            }
        }
        val unfrozenLines = unfrozen.filter { isLockRequired }.map { decision ->
            "${SafeText.quoted(decision.id)} version ${decision.version} is not frozen in versions.lock yet"
        }
        val all = buildList {
            addAll(lockLines)
            addAll(refusalLines)
            addAll(unfrozenLines)
        }
        return all.immutableList()
    }

    private fun lineOf(decision: CatalogDecision.Refused, refusal: CatalogRefusal): String {
        val texts = refusal.changes.map { change -> SafeText.quoted(change.pointer.text) }
        val pointers = texts.distinct()
        val joined = pointers.joinToString(prefix = " at ")
        val shownPointers = joined.takeIf { pointers.isNotEmpty() }.orEmpty()
        val reason = refusal.reason
        return "${SafeText.quoted(decision.id)} version ${decision.version} against frozen version " +
            "${refusal.locked} (${reason.code}): ${reason.message}$shownPointers"
    }

    /**
     * Tells whether [other] is the same report.
     *
     * @param other the other value.
     * @return `true` if both are equal in every property.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is FrozenReport && facts == other.facts

    /**
     * Returns a hash of the report.
     *
     * @return the hash.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Returns the counts of the report.
     *
     * @return the report.
     * @since 1.0.0
     */
    override fun toString(): String =
        "FrozenReport(problems=${problems.size}, refused=${refused.size}, unfrozen=${unfrozen.size}, isPassed=$isPassed)"
}
