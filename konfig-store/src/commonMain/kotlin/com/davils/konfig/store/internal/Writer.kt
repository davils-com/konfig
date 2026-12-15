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
import com.davils.konfig.store.history.ConfigSnapshot
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.store.storage.StorageFailure
import com.davils.kore.core.identity.generator.UuidV7Generator
import kotlinx.serialization.serializer

internal class Writer(private val context: StoreContext, id: String, private val history: History) {
    private val storage = context.storage
    private val recovery: Recovery = Recovery(context, id, history)
    private val journal: Resource = recovery.journal
    private val lock: Resource = Resource(ResourceArea.State, "$id/lock")

    suspend fun write(changes: List<Change>, cause: ConfigChangeCause, version: Int): Commit =
        stateLocked { recovery.recovered() ?: resourcesLocked(changes, cause, version) }

    suspend fun backup(texts: List<Pair<Resource, String?>>, label: String, version: Int): Attempt<ConfigSnapshot> {
        val done = storage.locked(listOf(lock), context.lockTimeout) { recordedAfterRecovery(texts, label, version) }
        return done.valueOr { refused -> Attempt.Refused(refused.resource, refused.failure) }
    }

    suspend fun recover(): Commit.Failed? {
        val done = storage.locked(listOf(lock), context.lockTimeout) { recovery.recovered() }
        return done.valueOr { refused -> Commit.Failed(refused.resource, refused.failure) }
    }

    private suspend fun stateLocked(block: suspend () -> Commit): Commit {
        val done = storage.locked(listOf(lock), context.lockTimeout, block)
        return done.valueOr { refused -> Commit.Failed(refused.resource, refused.failure) }
    }

    private suspend fun resourcesLocked(changes: List<Change>, cause: ConfigChangeCause, version: Int): Commit {
        val resources = changes.map(Change::resource)
        val sorted = resources.distinct().sorted()
        val done = storage.locked(sorted, context.lockTimeout) { checked(changes, cause, version) }
        return done.valueOr { refused -> Commit.Failed(refused.resource, refused.failure) }
    }

    private suspend fun checked(changes: List<Change>, cause: ConfigChangeCause, version: Int): Commit {
        val conflict = changes.firstNotNullOfOrNull { change -> conflictOf(change) }
        if (conflict != null) return conflict
        val millis = context.now()
        val blobs = changes.map { change -> change.beforeText?.let { text -> history.nameOf(text, millis) } }
        val entries = changes.zip(blobs) { change, blob ->
            JournalEntry(
                resource = change.resource.name,
                before = change.before.value,
                after = afterStampOf(change).value,
                blob = blob,
            )
        }
        val snapshot = SnapshotRecord(
            id = UuidV7Generator.next().toString(),
            at = millis,
            cause = cause.name,
            label = null,
            version = version,
            resources = changes.zip(blobs) { change, blob -> entryOf(change.resource, change.beforeText, blob) },
        ).takeIf { context.configuration.history.isEnabled }
        val record = JournalRecord(
            id = UuidV7Generator.next().toString(),
            cause = cause.name,
            isCommitted = false,
            entries = entries,
            snapshot = snapshot,
        )
        return journaled(Pending(changes, millis, record))
    }

    private suspend fun conflictOf(change: Change): Commit? =
        when (val stamp = storage.stampOf(change.resource, context.configuration.maxResourceSize)) {
            is Attempt.Ok -> Commit.Conflicted(change.resource).takeIf { stamp.value != change.before }
            is Attempt.Refused -> Commit.Failed(stamp.resource, stamp.failure)
        }

    private suspend fun journaled(pending: Pending): Commit {
        val text = StateFormat.encodedWithin(serializer<JournalRecord>(), pending.record, context.maxJournalLength)
            ?: return Commit.Failed(journal, StorageFailure.LimitExceeded)
        val failure = blobsWritten(pending) ?: journalWritten(text) ?: applied(pending) ?: marked(pending)
        return failure ?: finished(pending)
    }

    private suspend fun blobsWritten(pending: Pending): Commit? {
        val texts = pending.changes.mapNotNull(Change::beforeText)
        val stored = texts.map { text -> history.store(name = history.nameOf(text, pending.millis), text = text) }
        val refused = stored.filterIsInstance<Attempt.Refused>().firstOrNull() ?: return null
        return Commit.Failed(refused.resource, refused.failure)
    }

    private suspend fun journalWritten(text: String): Commit? {
        val written = storage.write(resource = journal, text = text, ifUnchanged = null, isPrivate = true)
        if (written == ResourceWrite.Written) return null
        val failure = when (written) {
            is ResourceWrite.Failed -> written.failure
            ResourceWrite.Written, ResourceWrite.Conflict -> StorageFailure.Failed
        }
        return Commit.Failed(journal, failure)
    }

    private suspend fun applied(pending: Pending): Commit? {
        val done = mutableListOf<Change>()
        val failure = pending.changes.firstNotNullOfOrNull { change ->
            val found = failureOf(change, apply(change))
            if (found == null) done += change
            found
        } ?: return null
        undone(done)
        return failure
    }

    private suspend fun marked(pending: Pending): Commit? {
        val record = pending.record
        val committed = JournalRecord(
            id = record.id,
            cause = record.cause,
            isCommitted = true,
            entries = record.entries,
            snapshot = record.snapshot,
        )
        val text = StateFormat.encoded(serializer<JournalRecord>(), committed)
        val failure = journalWritten(text) ?: return null
        undone(pending.changes)
        return failure
    }

    private suspend fun finished(pending: Pending): Commit {
        val snapshot = pending.record.snapshot
        snapshot?.let { found -> history.record(found) }
        storage.delete(journal, ifUnchanged = null)
        return Commit.Written(snapshot?.let(history::snapshotOf))
    }

    private suspend fun undone(done: List<Change>) {
        val isUndone = done.asReversed().all { change ->
            storage.restored(
                change.resource,
                text = change.beforeText,
                current = afterStampOf(change),
            ) == ResourceWrite.Written
        }
        if (isUndone) storage.delete(journal, ifUnchanged = null)
    }

    private fun afterStampOf(change: Change): ResourceStamp {
        val text = change.after ?: return ResourceStamp.ABSENT
        return ResourceStamp.of(storage.canonicalOf(change.resource, text))
    }

    private suspend fun apply(change: Change): ResourceWrite {
        val text = change.after ?: return storage.delete(change.resource, ifUnchanged = change.before)
        return storage.write(
            resource = change.resource,
            text = text,
            ifUnchanged = change.before,
            isPrivate = change.isPrivate,
        )
    }

    private fun failureOf(change: Change, write: ResourceWrite): Commit? = when (write) {
        ResourceWrite.Written -> null
        ResourceWrite.Conflict -> Commit.Conflicted(change.resource)
        is ResourceWrite.Failed -> Commit.Failed(change.resource, write.failure)
    }

    private suspend fun recordedAfterRecovery(
        texts: List<Pair<Resource, String?>>,
        label: String,
        version: Int,
    ): Attempt<ConfigSnapshot> {
        val failure = recovery.recovered() ?: return recorded(texts, label, version)
        return Attempt.Refused(failure.resource, failure.failure)
    }

    private suspend fun recorded(
        texts: List<Pair<Resource, String?>>,
        label: String,
        version: Int,
    ): Attempt<ConfigSnapshot> {
        val millis = context.now()
        val snapshot = SnapshotRecord(
            id = UuidV7Generator.next().toString(),
            at = millis,
            cause = null,
            label = label,
            version = version,
            resources = texts.map { (resource, text) ->
                entryOf(resource, text, text?.let { found -> history.nameOf(found, millis) })
            },
        )
        return when (val plan = history.planned(snapshot)) {
            is Attempt.Ok -> stored(texts = texts, millis = millis, plan = plan.value, snapshot = snapshot)
            is Attempt.Refused -> plan
        }
    }

    private suspend fun stored(
        texts: List<Pair<Resource, String?>>,
        millis: Long,
        plan: ManifestPlan,
        snapshot: SnapshotRecord,
    ): Attempt<ConfigSnapshot> {
        val present = texts.mapNotNull { (_, text) -> text }
        val stored = present.map { text -> history.store(history.nameOf(text, millis), text) }
        val refused = stored.filterIsInstance<Attempt.Refused>().firstOrNull()
        val failure = refused ?: history.saved(plan)?.let { found -> Attempt.Refused(history.manifest, found) }
        return failure ?: Attempt.Ok(history.snapshotOf(snapshot))
    }

    private fun entryOf(resource: Resource, text: String?, blob: String?): SnapshotEntry {
        val bytes = text?.encodeToByteArray()
        return SnapshotEntry(resource = resource.name, blob = blob, size = bytes?.run { size.toLong() } ?: 0L)
    }

    private data class Pending(val changes: List<Change>, val millis: Long, val record: JournalRecord)
}
