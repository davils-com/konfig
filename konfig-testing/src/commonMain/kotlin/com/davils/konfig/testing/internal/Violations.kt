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

package com.davils.konfig.testing.internal

import com.davils.konfig.testing.TestingLimits
import com.davils.konfig.testing.migration.FrozenReport
import com.davils.konfig.testing.migration.MigrationReport

internal object Violations {
    fun of(report: MigrationReport): String {
        val count = report.failures.size + report.omitted
        val header = "The definition ${report.id} breaks its migration contract with $count failures:"
        return listed(header, report.failures.map(Any::toString), report.omitted)
    }

    fun of(report: FrozenReport): String {
        val lines = report.lines()
        return listed("The catalog breaks its frozen versions with ${lines.size} failures:", lines, omitted = 0)
    }

    private fun listed(header: String, lines: List<String>, omitted: Int): String {
        val shown = lines.take(TestingLimits.MAX_SHOWN_FAILURES)
        val hidden = lines.size - shown.size + omitted
        val more = listOf("... and $hidden more").filter { hidden > 0 }
        val listing = buildList {
            add(header)
            shown.mapTo(this) { line -> "- $line" }
            addAll(more)
        }
        return listing.joinToString("\n")
    }
}
