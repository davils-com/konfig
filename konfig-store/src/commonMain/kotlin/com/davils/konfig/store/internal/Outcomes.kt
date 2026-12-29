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

package com.davils.konfig.store.internal

import com.davils.konfig.store.ConfigResult
import com.davils.konfig.store.Opening
import com.davils.konfig.store.StoreViolationCodes
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.StorageFailure

internal object Outcomes {
    private const val MANIFEST: String = "manifest"
    private const val NEWER: String = "a resource was written by a newer version of the definition"

    fun openingOf(loading: Loading.Refusal, version: Int): Opening<Nothing> = when (loading) {
        is Loading.Corrupt -> {
            Opening.Corrupt(loading.resource.name, loading.diagnostics)
        }

        is Loading.TooNew -> {
            Opening.TooNew(
                resource = loading.resource.name,
                stored = loading.stored,
                supported = version,
            )
        }

        is Loading.Invalid -> {
            Opening.Invalid(loading.diagnostics)
        }

        is Loading.Unavailable -> {
            Opening.Unavailable(loading.resource?.name, loading.failure)
        }
    }

    fun resultOf(loading: Loading.Refusal): ConfigResult = when (loading) {
        is Loading.Corrupt -> ConfigResult.Rejected(loading.diagnostics)
        is Loading.TooNew -> ConfigResult.ReadOnly(NEWER)
        is Loading.Invalid -> ConfigResult.Rejected(loading.diagnostics)
        is Loading.Unavailable -> ConfigResult.Failed(loading.resource?.name, loading.failure)
    }

    fun reasonsOf(loading: Loading.Refusal): FailureReasons = when (loading) {
        is Loading.Corrupt -> FailureReasons(diagnostics = loading.diagnostics)
        is Loading.Invalid -> FailureReasons(diagnostics = loading.diagnostics)
        is Loading.Unavailable -> FailureReasons(failure = loading.failure)
        is Loading.TooNew -> FailureReasons.NONE
    }

    fun reasonsOf(opening: Opening<*>): FailureReasons = when (opening) {
        is Opening.Corrupt -> FailureReasons(diagnostics = opening.diagnostics)
        is Opening.Invalid -> FailureReasons(diagnostics = opening.diagnostics)
        is Opening.Unavailable -> FailureReasons(failure = opening.failure)
        is Opening.Opened, is Opening.TooNew -> FailureReasons.NONE
    }

    fun failedOf(resource: Resource?, failure: StorageFailure, context: StoreContext): ConfigResult {
        val exceeded = resource?.takeIf { failure == StorageFailure.LimitExceeded }
            ?: return ConfigResult.Failed(resource?.name, failure)
        val isManifest = exceeded.fileName == MANIFEST
        return ConfigResult.LimitExceeded(
            resource = exceeded.name,
            code = StoreViolationCodes.MANIFEST_TOO_LARGE.takeIf {
                isManifest
            } ?: StoreViolationCodes.JOURNAL_TOO_LARGE,
            limit = context.maxManifestLength.takeIf { isManifest } ?: context.maxJournalLength,
        )
    }

    fun nameOf(result: ConfigResult): String = result::class.simpleName.orEmpty()

    fun nameOf(opening: Opening<*>): String = when (opening) {
        is Opening.Opened -> "Opened"
        is Opening.Invalid -> "Invalid"
        is Opening.Corrupt -> "Corrupt"
        is Opening.TooNew -> "TooNew"
        is Opening.Unavailable -> "Unavailable"
    }

    fun nameOf(loading: Loading.Refusal): String = when (loading) {
        is Loading.Corrupt -> "Corrupt"
        is Loading.TooNew -> "TooNew"
        is Loading.Invalid -> "Invalid"
        is Loading.Unavailable -> "Unavailable"
    }
}
