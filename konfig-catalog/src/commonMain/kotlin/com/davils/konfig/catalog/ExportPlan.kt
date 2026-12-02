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

package com.davils.konfig.catalog

import com.davils.konfig.catalog.internal.Writing
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * What [ConfigCatalog.plan] decided: a [CatalogDecision] for every entry and every locked id, the problems of the
 * previous `versions.lock`, and the files an accepted plan writes.
 *
 * @property application the name of the application.
 * @param decisions see [ExportPlan.decisions].
 * @param problems see [ExportPlan.problems].
 * @property export the files of the catalog; `versions.lock` holds every version of the previous lock and the
 * current version of every entry.
 * @since 1.0.0
 */
public class ExportPlan internal constructor(
    public val application: String,
    decisions: List<CatalogDecision>,
    problems: List<LockProblem>,
    public val export: CatalogExport,
) {
    /**
     * The decisions, ordered by id.
     *
     * @since 1.0.0
     */
    public val decisions: List<CatalogDecision> = decisions.immutableList()

    /**
     * The problems of the previous `versions.lock`; when there are any, [decisions] is empty and the plan refused.
     *
     * @since 1.0.0
     */
    public val problems: List<LockProblem> = problems.immutableList()

    /**
     * The refused decisions, ordered by id.
     *
     * @since 1.0.0
     */
    public val refused: List<CatalogDecision.Refused> get() = decisions.filterIsInstance<CatalogDecision.Refused>()

    /**
     * Whether the lock could be read and every decision is [CatalogDecision.Accepted].
     *
     * @since 1.0.0
     */
    public val isAccepted: Boolean = this.problems.isEmpty() && this.decisions.all { it is CatalogDecision.Accepted }

    /**
     * Writes [export] to [target], file by file in its order, `versions.lock` last, if the plan [isAccepted].
     *
     * A refused plan writes nothing. A failure of the target stops the writing: the files before it stay written,
     * and `versions.lock` is written only after every other file, so a failed write leaves the lock as it was and
     * the next plan decides the same. The target runs inside `attempted` of Kore: what it throws is reported, a
     * cancellation passes through.
     *
     * @param target where the files go.
     * @return the paths written, the refusal, or the failure.
     * @since 1.0.0
     */
    public suspend fun write(target: CatalogTarget): CatalogWriting {
        if (!isAccepted) return CatalogWriting.Refused
        return Writing.write(export.files, target)
    }

    /**
     * Returns the application, the number of decisions and problems and whether the plan is accepted.
     *
     * @return the description.
     * @since 1.0.0
     */
    override fun toString(): String =
        "ExportPlan($application, isAccepted=$isAccepted, decisions=${decisions.size}, problems=${problems.size})"
}
