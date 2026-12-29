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

package com.davils.konfig.store.fixture

import com.davils.konfig.core.change.ConfigChangeCause
import com.davils.konfig.store.ConfigEvent
import com.davils.konfig.store.StoreViolationCodes
import com.davils.konfig.store.internal.VersionStep

internal const val EVENT_DEFINITION: String = "server"
internal const val CORRUPT_OUTCOME: String = "Corrupt"
internal const val QUARANTINED_RESOURCE: String = "server.yaml"
internal const val QUARANTINE_NAME: String = "server.yaml.bad"
internal const val SNAPSHOT_ID: String = "kept"
internal const val EVENT_VERSION: Int = 4
internal const val RELOADED_CHANGES: Int = 3

private val CURRENT: VersionStep = VersionStep(from = emptyList(), to = EVENT_VERSION)

internal val EVERY_EVENT: List<ConfigEvent> = listOf(
    ConfigEvent.Opened(definition = EVENT_DEFINITION, resources = 2, versions = CURRENT),
    ConfigEvent.OpenFailed(definition = EVENT_DEFINITION, outcome = CORRUPT_OUTCOME),
    ConfigEvent.Written(
        definition = EVENT_DEFINITION,
        cause = ConfigChangeCause.Updated,
        resources = 1,
        versions = CURRENT,
    ),
    ConfigEvent.WriteFailed(definition = EVENT_DEFINITION, outcome = "Conflict"),
    ConfigEvent.Reloaded(definition = EVENT_DEFINITION, changes = RELOADED_CHANGES),
    ConfigEvent.ReloadFailed(definition = EVENT_DEFINITION, outcome = CORRUPT_OUTCOME),
    ConfigEvent.Quarantined(
        definition = EVENT_DEFINITION,
        resource = QUARANTINED_RESOURCE,
        quarantine = QUARANTINE_NAME,
    ),
    ConfigEvent.Recovered(definition = EVENT_DEFINITION, outcome = "RolledBack"),
    ConfigEvent.ManifestQuarantined(definition = EVENT_DEFINITION),
    ConfigEvent.SnapshotRefused(definition = EVENT_DEFINITION, code = StoreViolationCodes.MANIFEST_TOO_LARGE.value),
    ConfigEvent.PendingDropped(definition = EVENT_DEFINITION, outcome = "Failed"),
    ConfigEvent.Restored(definition = EVENT_DEFINITION, snapshot = SNAPSHOT_ID),
    ConfigEvent.Closed(definition = EVENT_DEFINITION),
)
