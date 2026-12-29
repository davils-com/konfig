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
import com.davils.konfig.core.change.ConfigChangeCause
import com.davils.konfig.core.layer.LayerRole
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.history.ConfigSnapshot
import com.davils.konfig.store.history.HistoryPolicy
import com.davils.konfig.store.internal.VersionStep
import com.davils.konfig.store.storage.KeyValueChange
import com.davils.konfig.store.storage.KeyValueListing
import com.davils.konfig.store.storage.KeyValueRead
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceChange
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.ResourceLock
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.store.storage.StorageFailure
import com.davils.kore.core.validation.violation.ViolationCode
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val FAILED_NAME: String = "Failed"
private const val RESYNCHRONIZED: String = "Resynchronized"
private const val SERVER_ID: String = "server"

private const val SECRET: String = "never-shown"
private const val NAME: String = "a.yaml"
private const val OTHER_NAME: String = "b.yaml"

private fun <T : Any> equality(value: T, same: T, other: T, shown: String) {
    value shouldBe same
    value.hashCode() shouldBe same.hashCode()
    value shouldNotBe other
    value.equals(SECRET) shouldBe false
    value.toString() shouldContain shown
}

private val LOCK: ResourceLock = ResourceLock { }

private fun snapshotOf(id: String): ConfigSnapshot = ConfigSnapshot(
    id = id,
    at = Instant.fromEpochMilliseconds(0L),
    cause = ConfigChangeCause.Updated,
    label = "label",
    version = 1,
    resources = listOf(NAME),
)

private fun limitExceededOf(code: ViolationCode): ConfigResult.LimitExceeded =
    ConfigResult.LimitExceeded(resource = NAME, code = code, limit = 1L)

private fun tooNewOf(stored: Int): Opening.TooNew = Opening.TooNew(resource = NAME, stored = stored, supported = 1)

private fun inspectedOf(name: String): InspectedResource = InspectedResource(
    name = name,
    scope = ConfigScope.User,
    profile = "local",
    role = LayerRole.Root,
    at = JsonPointer.ROOT,
    version = null,
    isPresent = true,
    isWritable = true,
    isNewer = false,
)

class ValuesTest : FunSpec({
    context("the values of storages") {
        test("compare by their content and never show a text or a value") {
            equality(
                value = ResourceRead.Present(SECRET, ResourceStamp.of(SECRET)),
                same = ResourceRead.Present(SECRET, ResourceStamp.of(SECRET)),
                other = ResourceRead.Present("x", ResourceStamp.of("x")),
                shown = "stamp",
            )
            ResourceRead.Present(SECRET, ResourceStamp.of(SECRET)).toString() shouldNotContain SECRET
            equality(
                value = ResourceRead.TooLarge(1L),
                same = ResourceRead.TooLarge(1L),
                other = ResourceRead.TooLarge(2L),
                shown = "TooLarge(1)",
            )
            equality(
                value = ResourceRead.Failed(StorageFailure.Failed),
                same = ResourceRead.Failed(StorageFailure.Failed),
                other = ResourceRead.Failed(StorageFailure.Locked),
                shown = FAILED_NAME,
            )
            equality(
                value = ResourceWrite.Failed(StorageFailure.Failed),
                same = ResourceWrite.Failed(StorageFailure.Failed),
                other = ResourceWrite.Failed(StorageFailure.Locked),
                shown = FAILED_NAME,
            )
            equality(
                value = ResourceListing.Listed(listOf(NAME)),
                same = ResourceListing.Listed(listOf(NAME)),
                other = ResourceListing.Listed(emptyList()),
                shown = "Listed(1)",
            )
            equality(
                value = ResourceListing.Failed(StorageFailure.Failed),
                same = ResourceListing.Failed(StorageFailure.Failed),
                other = ResourceListing.Failed(StorageFailure.Locked),
                shown = FAILED_NAME,
            )
            equality(
                value = ResourceLocking.Locked(LOCK),
                same = ResourceLocking.Locked(LOCK),
                other = ResourceLocking.Locked { },
                shown = "Locked",
            )
            equality(
                value = ResourceLocking.Failed(StorageFailure.Locked),
                same = ResourceLocking.Failed(StorageFailure.Locked),
                other = ResourceLocking.Failed(StorageFailure.Failed),
                shown = FAILED_NAME,
            )
            equality(
                value = ResourceChange.Changed(config(NAME)),
                same = ResourceChange.Changed(config(NAME)),
                other = ResourceChange.Changed(config(OTHER_NAME)),
                shown = NAME,
            )
            equality(
                value = KeyValueRead.Value(SECRET),
                same = KeyValueRead.Value(SECRET),
                other = KeyValueRead.Value("x"),
                shown = "Value",
            )
            KeyValueRead.Value(SECRET).toString() shouldNotContain SECRET
            equality(
                value = KeyValueRead.Failed(StorageFailure.Failed),
                same = KeyValueRead.Failed(StorageFailure.Failed),
                other = KeyValueRead.Failed(StorageFailure.Locked),
                shown = FAILED_NAME,
            )
            equality(
                value = KeyValueListing.Listed(listOf("k")),
                same = KeyValueListing.Listed(listOf("k")),
                other = KeyValueListing.Listed(emptyList()),
                shown = "Listed(1)",
            )
            equality(
                value = KeyValueListing.Failed(StorageFailure.Failed),
                same = KeyValueListing.Failed(StorageFailure.Failed),
                other = KeyValueListing.Failed(StorageFailure.Locked),
                shown = FAILED_NAME,
            )
            equality(
                value = KeyValueChange.Changed("k"),
                same = KeyValueChange.Changed("k"),
                other = KeyValueChange.Changed("j"),
                shown = "k",
            )
            equality(value = config(NAME), same = config(NAME), other = config(OTHER_NAME), shown = NAME)
            config(NAME) shouldNotBe Resource(ResourceArea.State, NAME)
            listOf(
                ResourceRead.Absent,
                ResourceWrite.Written,
                ResourceWrite.Conflict,
                ResourceChange.Resynchronized,
                KeyValueRead.Absent,
                KeyValueChange.Resynchronized,
            ).map(
                Any::toString,
            ) shouldBe listOf("Absent", "Written", "Conflict", RESYNCHRONIZED, "Absent", RESYNCHRONIZED)
            shouldThrow<IllegalArgumentException> {
                Resource(
                    ResourceArea.Config,
                    "../$SECRET",
                )
            }.message.orEmpty() shouldContain "no name"
        }
    }

    context("the values of configurations") {
        test("compare by their content") {
            equality(
                value = ConfigResult.Recorded(snapshotOf("s")),
                same = ConfigResult.Recorded(snapshotOf("s")),
                other = ConfigResult.Recorded(snapshotOf("t")),
                shown = "Recorded(s)",
            )
            equality(
                value = ConfigResult.Conflict(NAME),
                same = ConfigResult.Conflict(NAME),
                other = ConfigResult.Conflict(OTHER_NAME),
                shown = NAME,
            )
            equality(
                value = ConfigResult.ReadOnly("r"),
                same = ConfigResult.ReadOnly("r"),
                other = ConfigResult.ReadOnly("s"),
                shown = "ReadOnly(r)",
            )
            equality(
                value = ConfigResult.Failed(NAME, StorageFailure.Failed),
                same = ConfigResult.Failed(NAME, StorageFailure.Failed),
                other = ConfigResult.Failed(null, StorageFailure.Failed),
                shown = NAME,
            )
            ConfigResult.Failed(null, StorageFailure.Failed).toString() shouldContain "store"
            equality(
                value = limitExceededOf(StoreViolationCodes.JOURNAL_TOO_LARGE),
                same = limitExceededOf(StoreViolationCodes.JOURNAL_TOO_LARGE),
                other = limitExceededOf(StoreViolationCodes.MANIFEST_TOO_LARGE),
                shown = "journal-too-large",
            )
            equality(
                value = tooNewOf(stored = 2),
                same = tooNewOf(stored = 2),
                other = tooNewOf(stored = 1),
                shown = "stored=2",
            )
            equality(
                value = Opening.Unavailable(NAME, StorageFailure.Failed),
                same = Opening.Unavailable(NAME, StorageFailure.Failed),
                other = Opening.Unavailable(null, StorageFailure.Failed),
                shown = NAME,
            )
            equality(
                value = ConfigUpdate.Changed(emptyList()),
                same = ConfigUpdate.Changed(emptyList()),
                other = ConfigUpdate.Resynchronized,
                shown = "Changed(0)",
            )
            equality(value = inspectedOf(NAME), same = inspectedOf(NAME), other = inspectedOf(OTHER_NAME), shown = NAME)
            equality(value = snapshotOf("s"), same = snapshotOf("s"), other = snapshotOf("t"), shown = "label")
            val unlabelled = snapshotOf("s").copyWithoutLabel()
            unlabelled.toString() shouldContain "cause=Updated"
            val scope = ScopeOptions(
                scope = ConfigScope.User,
                resource = NAME,
                isReadOnly = false,
                isEnforced = false,
                at = JsonPointer.ROOT,
            )
            equality(
                value = scope,
                same = ScopeOptions(
                    scope = ConfigScope.User,
                    resource = NAME,
                    isReadOnly = false,
                    isEnforced = false,
                    at = JsonPointer.ROOT,
                ),
                other = ScopeOptions(
                    scope = ConfigScope.User,
                    resource = NAME,
                    isReadOnly = true,
                    isEnforced = false,
                    at = JsonPointer.ROOT,
                ),
                shown = NAME,
            )
            val policy = HistoryPolicy(
                isEnabled = true,
                maxEntries = 1,
                maxSize = 1L,
                maxAge = 1.seconds,
                grace = 1.seconds,
            )
            equality(
                value = policy,
                same = HistoryPolicy(
                    isEnabled = true,
                    maxEntries = 1,
                    maxSize = 1L,
                    maxAge = 1.seconds,
                    grace = 1.seconds,
                ),
                other = HistoryPolicy(
                    isEnabled = false,
                    maxEntries = 1,
                    maxSize = 1L,
                    maxAge = 1.seconds,
                    grace = 1.seconds,
                ),
                shown = "maxEntries=1",
            )
            equality(
                value = Coalescing(debounce = 1.seconds, maxDelay = 2.seconds),
                same = Coalescing(debounce = 1.seconds, maxDelay = 2.seconds),
                other = Coalescing(debounce = 1.seconds, maxDelay = 3.seconds),
                shown = "maxDelay",
            )
            listOf(ConfigResult.Unchanged, ConfigResult.Closed, ConfigUpdate.Resynchronized).map(Any::toString) shouldBe
                listOf("Unchanged", "Closed", RESYNCHRONIZED)
        }

        test("describe the events by names and numbers only") {
            listOf(
                ConfigEvent.Opened(SERVER_ID, 1, VersionStep(from = listOf(1), to = 2)),
                ConfigEvent.OpenFailed(definition = SERVER_ID, outcome = "Corrupt"),
                ConfigEvent.Written(
                    definition = SERVER_ID,
                    cause = ConfigChangeCause.Updated,
                    resources = 1,
                    versions = VersionStep(from = emptyList(), to = 2),
                ),
                ConfigEvent.WriteFailed(definition = SERVER_ID, outcome = "Conflict"),
                ConfigEvent.Reloaded(SERVER_ID, 1),
                ConfigEvent.ReloadFailed(definition = SERVER_ID, outcome = "Invalid"),
                ConfigEvent.Quarantined(definition = SERVER_ID, resource = NAME, quarantine = OTHER_NAME),
                ConfigEvent.Recovered(definition = SERVER_ID, outcome = "Completed"),
                ConfigEvent.ManifestQuarantined(SERVER_ID),
                ConfigEvent.Restored(definition = SERVER_ID, snapshot = "s"),
                ConfigEvent.Closed(SERVER_ID),
                ConfigEvent.SnapshotRefused(definition = SERVER_ID, code = "code"),
                ConfigEvent.PendingDropped(definition = SERVER_ID, outcome = FAILED_NAME),
            ).forEach { event -> event.toString() shouldContain SERVER_ID }
        }
    }
})

private fun ConfigSnapshot.copyWithoutLabel(): ConfigSnapshot =
    ConfigSnapshot(id = id, at = at, cause = cause, label = null, version = version, resources = resources)
