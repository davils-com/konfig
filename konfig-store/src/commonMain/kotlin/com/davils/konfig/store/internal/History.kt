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

import com.davils.konfig.core.change.ConfigChangeCause
import com.davils.konfig.store.ConfigEvent
import com.davils.konfig.store.StoreViolationCodes
import com.davils.konfig.store.history.ConfigSnapshot
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.store.storage.StorageFailure
import kotlinx.serialization.serializer
import kotlin.time.Instant

private const val MANIFEST: String = "manifest"
private const val BLOBS: String = "blobs"
private const val SEPARATOR: Char = '-'

internal class History(private val context: StoreContext, private val id: String) {
    private val storage = context.storage
    private val policy = context.configuration.history
    val manifest: Resource = Resource(ResourceArea.State, "$id/$MANIFEST")

    fun nameOf(text: String, millis: Long): String = "$id/$BLOBS/$millis$SEPARATOR${ResourceStamp.of(text)}"

    suspend fun store(name: String, text: String): Attempt<String> {
        val blob = Resource(ResourceArea.State, name)
        return when (val written = storage.write(resource = blob, text = text, ifUnchanged = null, isPrivate = true)) {
            ResourceWrite.Written -> Attempt.Ok(name)
            ResourceWrite.Conflict -> Attempt.Refused(blob, StorageFailure.Failed)
            is ResourceWrite.Failed -> Attempt.Refused(blob, written.failure)
        }
    }

    suspend fun text(name: String): Attempt<String> {
        val blob = Resource.parseOrNull(
            ResourceArea.State,
            name,
        ) ?: return Attempt.Refused(null, StorageFailure.Corrupt)
        return when (val read = storage.read(blob, context.configuration.maxResourceSize)) {
            is ResourceRead.Present -> verified(blob, read.text)
            ResourceRead.Absent -> Attempt.Refused(blob, StorageFailure.Corrupt)
            is ResourceRead.TooLarge -> Attempt.Refused(blob, StorageFailure.TooLarge)
            is ResourceRead.Failed -> Attempt.Refused(blob, read.failure)
        }
    }

    suspend fun manifest(): Attempt<ManifestRecord> =
        when (val read = storage.read(manifest, context.maxManifestLength)) {
            ResourceRead.Absent -> {
                Attempt.Ok(ManifestRecord(emptyList()))
            }

            is ResourceRead.Present -> {
                parsed(read)
            }

            is ResourceRead.TooLarge -> {
                quarantined(
                    Quarantine(resource = manifest, text = "", stamp = null, kind = Quarantines.CORRUPT),
                )
            }

            is ResourceRead.Failed -> {
                Attempt.Refused(manifest, read.failure)
            }
        }

    suspend fun record(snapshot: SnapshotRecord): StorageFailure? = when (val plan = planned(snapshot)) {
        is Attempt.Ok -> saved(plan.value)
        is Attempt.Refused -> plan.failure
    }

    suspend fun planned(snapshot: SnapshotRecord): Attempt<ManifestPlan> = when (val read = manifest()) {
        is Attempt.Ok -> {
            val others = read.value.snapshots.filterNot { found -> found.id == snapshot.id }
            plannedFrom(pruned(others + snapshot))
        }

        is Attempt.Refused -> {
            read
        }
    }

    suspend fun saved(plan: ManifestPlan): StorageFailure? {
        val written = storage.write(resource = manifest, text = plan.text, ifUnchanged = null, isPrivate = true)
        val failure = when (written) {
            is ResourceWrite.Failed -> written.failure
            ResourceWrite.Written, ResourceWrite.Conflict -> null
        }
        if (failure == null) collected(plan.record)
        return failure
    }

    suspend fun records(): List<SnapshotRecord> {
        val read = manifest() as? Attempt.Ok ?: return emptyList()
        return read.value.snapshots
    }

    suspend fun snapshots(): List<ConfigSnapshot> {
        val newest = records().asReversed()
        return newest.map(::snapshotOf)
    }

    suspend fun find(snapshotId: String): SnapshotRecord? = records().firstOrNull { record -> record.id == snapshotId }

    private fun plannedFrom(snapshots: List<SnapshotRecord>): Attempt<ManifestPlan> {
        val fitting = encodedWithout(snapshots, dropped = emptyList()) ?: prunedToFit(snapshots)
            ?: return Attempt.Refused(manifest, refused())
        return Attempt.Ok(fitting)
    }

    private fun prunedToFit(snapshots: List<SnapshotRecord>): ManifestPlan? {
        val newest = snapshots.last()
        val droppable = snapshots.filter { snapshot -> snapshot.label == null && snapshot.id != newest.id }
        var best = encodedWithout(snapshots, droppable) ?: return null
        var low = 0
        var high = droppable.size
        while (low < high) {
            val middle = (low + high) / 2
            val found = encodedWithout(snapshots, droppable.take(middle))
            if (found == null) low = middle + 1
            if (found != null) {
                high = middle
                best = found
            }
        }
        return best
    }

    private fun encodedWithout(snapshots: List<SnapshotRecord>, dropped: List<SnapshotRecord>): ManifestPlan? {
        val ids = dropped.map(SnapshotRecord::id).toSet()
        val record = ManifestRecord(snapshots.filterNot { snapshot -> snapshot.id in ids })
        val text = StateFormat.encodedWithin(serializer<ManifestRecord>(), record, context.maxManifestLength)
        return text?.let { found -> ManifestPlan(record = record, text = found) }
    }

    private fun refused(): StorageFailure {
        val code = StoreViolationCodes.MANIFEST_TOO_LARGE.value
        context.telemetry.emit(ConfigEvent.SnapshotRefused(definition = id, code = code))
        return StorageFailure.LimitExceeded
    }

    private suspend fun collected(record: ManifestRecord) {
        val names = when (val listing = storage.list(ResourceArea.State, id)) {
            is ResourceListing.Listed -> listing.names
            is ResourceListing.Failed -> return
        }
        if (names.any(Quarantines::isQuarantine)) return
        val blobs = when (val listing = storage.list(ResourceArea.State, "$id/$BLOBS")) {
            is ResourceListing.Listed -> listing.names
            is ResourceListing.Failed -> emptyList()
        }
        val referenced = record.snapshots.flatMap { snapshot -> snapshot.resources.mapNotNull(SnapshotEntry::blob) }
        val oldest = context.now() - policy.grace.inWholeMilliseconds
        val stale = blobs.filter { name ->
            val millis = name.substringBefore(SEPARATOR).toLongOrNull() ?: Long.MAX_VALUE
            "$id/$BLOBS/$name" !in referenced && millis < oldest
        }
        stale.forEach { name -> storage.delete(Resource(ResourceArea.State, "$id/$BLOBS/$name"), ifUnchanged = null) }
    }

    private fun pruned(snapshots: List<SnapshotRecord>): List<SnapshotRecord> {
        val oldest = context.now() - policy.maxAge.inWholeMilliseconds
        val newest = snapshots.asReversed().take(policy.maxEntries)
        val recent = newest.filter { snapshot -> snapshot.label != null || snapshot.at >= oldest }
        var size = 0L
        val kept = recent.filterIndexedTo(mutableSetOf()) { index, snapshot ->
            val isKept = index == 0 || snapshot.label != null || size + snapshot.size <= policy.maxSize
            if (isKept) size += snapshot.size
            isKept
        }
        return snapshots.filter { snapshot -> snapshot in kept }
    }

    private suspend fun parsed(read: ResourceRead.Present): Attempt<ManifestRecord> {
        val record = StateFormat.decoded(serializer<ManifestRecord>(), read.text)
            ?: return quarantined(
                Quarantine(resource = manifest, text = read.text, stamp = read.stamp, kind = Quarantines.CORRUPT),
            )
        return Attempt.Ok(record)
    }

    private suspend fun quarantined(quarantine: Quarantine): Attempt<ManifestRecord> {
        Quarantines.moved(storage = storage, quarantine = quarantine, millis = context.now())
            ?: return Attempt.Refused(manifest, StorageFailure.Corrupt)
        context.telemetry.quarantined()
        context.telemetry.emit(ConfigEvent.ManifestQuarantined(id))
        return Attempt.Ok(ManifestRecord(emptyList()))
    }

    private fun verified(blob: Resource, text: String): Attempt<String> {
        val expected = blob.fileName.substringAfter(SEPARATOR)
        if (ResourceStamp.of(text).value != expected) return Attempt.Refused(blob, StorageFailure.Corrupt)
        return Attempt.Ok(text)
    }

    fun snapshotOf(record: SnapshotRecord): ConfigSnapshot = ConfigSnapshot(
        id = record.id,
        at = Instant.fromEpochMilliseconds(record.at),
        cause = ConfigChangeCause.entries.firstOrNull { cause -> cause.name == record.cause },
        label = record.label,
        version = record.version,
        resources = record.resources.map(SnapshotEntry::resource),
    )
}
