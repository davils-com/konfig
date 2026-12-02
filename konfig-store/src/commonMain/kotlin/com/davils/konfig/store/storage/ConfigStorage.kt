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

package com.davils.konfig.store.storage

import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/**
 * Where a configuration store keeps its texts and its state: the provider interface a store reads, writes, locks and
 * watches through, and the only way a store touches storage.
 *
 * Konfig ships [fileStorage] over a file system of Katalog, [keyValueStorage] over a key-value store such as Web
 * Storage and [memoryStorage]. An own storage implements every function without throwing: what fails is returned as a
 * typed failure. A storage must keep these promises, on which the store builds its crash safety:
 * - [write] replaces the text of one resource atomically: a reader sees the old text or the new one, never a part.
 * - [read] returns a text and its stamp, which is always [ResourceStamp.of] the text it returns.
 * - A storage may keep a text of [ResourceArea.Config] in a canonical form, such as one key per value, and then
 *   returns that form: comments and layout may be lost, but never a value. [canonicalOf] tells which text a write
 *   leaves. A text of [ResourceArea.State] is kept exactly.
 * - [write] and [delete] with a stamp change nothing and return [ResourceWrite.Conflict] unless the resource still
 *   has that stamp, the stamp of the text [read] returns; a write leaves the stamp of [canonicalOf] its text.
 * - [lock] grants a lock to one holder at a time among every store that uses the same storage, and waits at most its
 *   timeout; the store holds a lock around every write.
 * - [read] refuses a resource whose returned text is larger than its `maxSize`.
 * - [watch] may omit the changes the storage made for its own writes; the store recognizes its own writes by their
 *   stamps and never relies on seeing them.
 *
 * @since 1.0.0
 */
public interface ConfigStorage {
    /**
     * A short lower-case name of the kind of storage, such as `files`, shown in meters.
     *
     * @since 1.0.0
     */
    public val kind: String

    /**
     * Whether the storage can only be read, such as an archive; a store then never writes or locks it.
     *
     * @since 1.0.0
     */
    public val isReadOnly: Boolean

    /**
     * Reads [resource].
     *
     * @param resource the resource.
     * @param maxSize the most bytes of the returned text; a larger one is [ResourceRead.TooLarge].
     * @return the text and its stamp, [ResourceStamp.of] that text, or why there is none. The text of
     * [ResourceArea.Config] may be the canonical form of what was written, see [canonicalOf].
     * @since 1.0.0
     */
    public suspend fun read(resource: Resource, maxSize: Long): ResourceRead

    /**
     * Replaces the text of [resource] with [text] atomically, creating it if needed. The storage keeps
     * [canonicalOf] the text, so that the resource has the stamp [ResourceStamp.of] that form afterwards.
     *
     * @param resource the resource.
     * @param text the new text.
     * @param ifUnchanged the stamp the resource must have, [ResourceStamp.ABSENT] if it must not exist, or `null`
     * to write whatever it holds.
     * @param isPrivate whether the text may hold secrets, so that the storage writes it where only the owner can
     * read it, as far as it can.
     * @return whether it was written.
     * @since 1.0.0
     */
    public suspend fun write(
        resource: Resource,
        text: String,
        ifUnchanged: ResourceStamp?,
        isPrivate: Boolean,
    ): ResourceWrite

    /**
     * Deletes [resource]; deleting a resource that does not exist succeeds.
     *
     * @param resource the resource.
     * @param ifUnchanged the stamp the resource must have, or `null` to delete whatever it holds.
     * @return whether it is gone.
     * @since 1.0.0
     */
    public suspend fun delete(resource: Resource, ifUnchanged: ResourceStamp?): ResourceWrite

    /**
     * Returns the text [read] returns after [text] was written to [resource]: [text] itself for a storage that keeps
     * texts exactly, which is the default, or its canonical form, which holds the same values but may lose comments
     * and layout. A text of [ResourceArea.State] is always returned as it is. Never throws.
     *
     * @param resource the resource.
     * @param text the text to write.
     * @return the text the storage keeps.
     * @since 1.0.0
     */
    public fun canonicalOf(resource: Resource, text: String): String = text

    /**
     * Lists the resources directly in [directory] of [area], at most [com.davils.konfig.store.StoreLimits.MAX_LISTED_RESOURCES].
     *
     * @param area the area.
     * @param directory the directory, such as `hosts`, or the empty text for the root.
     * @return the names, or why there are none; a missing directory lists nothing.
     * @since 1.0.0
     */
    public suspend fun list(area: ResourceArea, directory: String): ResourceListing

    /**
     * Takes the exclusive lock named after [resource], waiting at most [timeout].
     *
     * @param resource the resource whose lock is taken; the resource itself need not exist.
     * @param timeout how long to wait.
     * @return the lock, or [StorageFailure.Locked] after the timeout.
     * @since 1.0.0
     */
    public suspend fun lock(resource: Resource, timeout: Duration): ResourceLocking

    /**
     * Returns the changes of the resources of [ResourceArea.Config]; an empty flow if the storage cannot watch. The
     * changes of other writers are reported; those of own writes may be reported or omitted.
     *
     * @return the changes.
     * @since 1.0.0
     */
    public fun watch(): Flow<ResourceChange>
}
