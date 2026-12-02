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

import com.davils.konfig.store.ConfigEvent
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.store.storage.StorageFailure
import kotlinx.serialization.serializer

private const val COMPLETED: String = "Completed"
private const val ROLLED_BACK: String = "RolledBack"
private const val CONFLICTED: String = "Conflicted"

internal class Recovery(private val context: StoreContext, private val id: String, private val history: History) {
    private val storage = context.storage

    val journal: Resource = Resource(ResourceArea.State, "$id/journal")

    suspend fun recovered(): Commit.Failed? = when (val read = storage.read(journal, context.maxJournalLength)) {
        ResourceRead.Absent -> null
        is ResourceRead.Present -> settled(read)
        is ResourceRead.TooLarge -> setAside(quarantineOf(text = "", stamp = null, kind = Quarantines.CORRUPT))
        is ResourceRead.Failed -> Commit.Failed(journal, read.failure)
    }

    private suspend fun settled(read: ResourceRead.Present): Commit.Failed? {
        val record = StateFormat.decoded(serializer<JournalRecord>(), read.text)
            ?: return setAside(quarantineOf(text = read.text, stamp = read.stamp, kind = Quarantines.CORRUPT))
        return when (record.isCommitted) {
            true -> completed(record)
            false -> rolledBackLocked(read, record)
        }
    }

    private suspend fun completed(record: JournalRecord): Commit.Failed? {
        record.snapshot?.let { snapshot -> history.record(snapshot) }
        storage.delete(journal, ifUnchanged = null)
        reported(COMPLETED)
        return null
    }

    private suspend fun rolledBackLocked(read: ResourceRead.Present, record: JournalRecord): Commit.Failed? {
        val resources = record.entries.mapNotNull { entry -> Resource.parseOrNull(ResourceArea.Config, entry.resource) }
        val sorted = resources.distinct().sorted()
        val done = storage.locked(sorted, context.lockTimeout) { rolledBack(read, record) }
        return done.valueOr { refused -> Commit.Failed(refused.resource, refused.failure) }
    }

    private suspend fun rolledBack(read: ResourceRead.Present, record: JournalRecord): Commit.Failed? {
        val outcomes = record.entries.map { entry -> restoredEntry(entry) }
        val failure = outcomes.filterIsInstance<Attempt.Refused>().firstOrNull()
        return failure?.let { found -> Commit.Failed(found.resource, found.failure) } ?: settledWith(read, outcomes)
    }

    private suspend fun settledWith(read: ResourceRead.Present, outcomes: List<Attempt<Boolean>>): Commit.Failed? {
        val isClean = outcomes.all { outcome -> outcome == Attempt.Ok(true) }
        if (isClean) return cleaned(read)
        return setAside(quarantineOf(text = read.text, stamp = read.stamp, kind = Quarantines.CONFLICT))
    }

    private suspend fun cleaned(read: ResourceRead.Present): Commit.Failed? {
        storage.delete(journal, ifUnchanged = read.stamp)
        reported(ROLLED_BACK)
        return null
    }

    private suspend fun restoredEntry(entry: JournalEntry): Attempt<Boolean> {
        val resource = Resource.parseOrNull(ResourceArea.Config, entry.resource) ?: return Attempt.Ok(false)
        return when (val current = storage.stampOf(resource, context.configuration.maxResourceSize)) {
            is Attempt.Refused -> current
            is Attempt.Ok -> rolledBackEntry(resource, entry, current.value)
        }
    }

    private suspend fun rolledBackEntry(
        resource: Resource,
        entry: JournalEntry,
        current: ResourceStamp,
    ): Attempt<Boolean> {
        val isBefore = current.value == entry.before
        val isAfter = current.value == entry.after
        val isRestorable = isAfter && !isBefore
        val isRestored = isRestorable && restoredBefore(resource, entry, current)
        return Attempt.Ok(isBefore || isRestored)
    }

    private suspend fun restoredBefore(resource: Resource, entry: JournalEntry, current: ResourceStamp): Boolean {
        val blob = entry.blob?.let { name -> history.text(name) }
        val text = (blob as? Attempt.Ok)?.value
        val isAbsent = entry.before == ResourceStamp.ABSENT.value
        val isMissing = text == null
        val isConsistent = isAbsent == isMissing
        return isConsistent && storage.restored(resource, text, current) == ResourceWrite.Written
    }

    private suspend fun setAside(quarantine: Quarantine): Commit.Failed? {
        Quarantines.moved(storage = storage, quarantine = quarantine, millis = context.now())
            ?: return Commit.Failed(journal, StorageFailure.Corrupt)
        context.telemetry.quarantined()
        reported(CONFLICTED)
        return null
    }

    private fun quarantineOf(text: String, stamp: ResourceStamp?, kind: String): Quarantine =
        Quarantine(resource = journal, text = text, stamp = stamp, kind = kind)

    private fun reported(outcome: String) {
        context.telemetry.recovered(outcome)
        context.telemetry.emit(ConfigEvent.Recovered(definition = id, outcome = outcome))
    }
}
