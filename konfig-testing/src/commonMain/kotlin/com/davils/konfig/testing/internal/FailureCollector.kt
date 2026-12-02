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

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.testing.TestingLimits
import com.davils.konfig.testing.migration.MigrationCheck
import com.davils.konfig.testing.migration.MigrationFailure
import com.davils.konfig.testing.migration.MigrationSample

internal class FailureCollector {
    val kept: MutableList<MigrationFailure> = mutableListOf()

    var omitted: Int = 0
        private set

    fun add(check: MigrationCheck, sample: MigrationSample?, version: Int, pointer: JsonPointer, message: String) {
        added(
            MigrationFailure(
                check = check,
                sample = sample?.name,
                version = version,
                pointer = pointer,
                code = null,
                message = message,
            ),
        )
    }

    fun add(check: MigrationCheck, sample: MigrationSample, version: Int, diagnostic: ConfigDiagnostic) {
        added(
            MigrationFailure(
                check = check,
                sample = sample.name,
                version = version,
                pointer = diagnostic.pointer,
                code = diagnostic.code,
                message = diagnostic.message,
            ),
        )
    }

    private fun added(failure: MigrationFailure) {
        if (kept.size >= TestingLimits.MAX_FAILURES) {
            omitted += 1
            return
        }
        kept += failure
    }
}
