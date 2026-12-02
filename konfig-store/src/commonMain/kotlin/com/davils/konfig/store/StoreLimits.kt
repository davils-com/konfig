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

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * The upper bounds a configuration store, its storages, its history and its collections are held to.
 *
 * Every limit is checked before the work that grows with it: the size of a resource before it is read, the number
 * of keys and the length of a value before anything is written. Whatever lies beyond a limit is refused and
 * reported once, never truncated silently. The `MAX_*` values that a builder may change are its defaults; the
 * matching `HARD_*` values are the ceilings no builder can raise them above. The limits of the texts, the includes
 * and the files of a single configuration are those of its definition.
 *
 * @since 1.0.0
 */
public object StoreLimits {
    /**
     * The default largest resource, such as a file, in bytes that a store reads; a larger one is refused before it
     * is read.
     *
     * @since 1.0.0
     */
    public const val MAX_RESOURCE_SIZE: Long = 1_048_576L

    /**
     * The ceiling of the largest resource.
     *
     * @since 1.0.0
     */
    public const val HARD_RESOURCE_SIZE: Long = 16_777_216L

    /**
     * The longest name of a resource, such as `user/server.yaml`.
     *
     * @since 1.0.0
     */
    public const val MAX_RESOURCE_NAME_LENGTH: Int = 256

    /**
     * The most resources one listing of a storage returns, such as the matches of a glob of an include or the items
     * of a collection; a longer listing is refused.
     *
     * @since 1.0.0
     */
    public const val MAX_LISTED_RESOURCES: Int = 4_096

    /**
     * The default most keys one resource takes in a key-value storage.
     *
     * @since 1.0.0
     */
    public const val MAX_KEYS: Int = 1_024

    /**
     * The most earlier generations of one resource a key-value storage keeps for readers that are still reading
     * them; an older one, or one past the grace, is removed by the next write of the resource.
     *
     * @since 1.0.0
     */
    public const val MAX_RETIRED_GENERATIONS: Int = 8

    /**
     * The ceiling of the most keys of one resource.
     *
     * @since 1.0.0
     */
    public const val HARD_KEYS: Int = 16_384

    /**
     * The default longest value of one key in a key-value storage, in UTF-16 code units.
     *
     * @since 1.0.0
     */
    public const val MAX_VALUE_LENGTH: Int = 65_536

    /**
     * The ceiling of the longest value of one key.
     *
     * @since 1.0.0
     */
    public const val HARD_VALUE_LENGTH: Int = 1_048_576

    /**
     * The default most snapshots the history of one configuration keeps.
     *
     * @since 1.0.0
     */
    public const val MAX_HISTORY_ENTRIES: Int = 50

    /**
     * The ceiling of the most snapshots of one history.
     *
     * @since 1.0.0
     */
    public const val HARD_HISTORY_ENTRIES: Int = 1_000

    /**
     * The default most bytes of the texts the snapshots of one history keep together.
     *
     * @since 1.0.0
     */
    public const val MAX_HISTORY_SIZE: Long = 67_108_864L

    /**
     * The ceiling of the most bytes of one history.
     *
     * @since 1.0.0
     */
    public const val HARD_HISTORY_SIZE: Long = 1_073_741_824L

    /**
     * The longest journal of a write, in bytes. A store checks the journal before a write and refuses the write with
     * [ConfigResult.LimitExceeded] and [StoreViolationCodes.JOURNAL_TOO_LARGE] if it would be longer, so it never
     * writes a journal it would not read again; a longer one it finds is never read but set aside.
     *
     * @since 1.0.0
     */
    public const val MAX_JOURNAL_LENGTH: Int = 1_048_576

    /**
     * The longest manifest of a history, in bytes. Before a snapshot is recorded, the store drops the oldest
     * snapshots without a label until the manifest fits; if it still does not, the snapshot is refused with
     * [StoreViolationCodes.MANIFEST_TOO_LARGE], a backup as [ConfigResult.LimitExceeded] and the snapshot of a write
     * as [ConfigEvent.SnapshotRefused], while the write itself goes through. A longer manifest a store finds is never
     * read but set aside like a damaged one, and the texts it refers to are kept.
     *
     * @since 1.0.0
     */
    public const val MAX_MANIFEST_LENGTH: Int = 4_194_304

    /**
     * The default most changes that wait for one collector of the changes of a configuration before it receives a
     * resynchronisation instead.
     *
     * @since 1.0.0
     */
    public const val MAX_PENDING_CHANGES: Int = 256

    /**
     * The ceiling of the most waiting changes.
     *
     * @since 1.0.0
     */
    public const val HARD_PENDING_CHANGES: Int = 65_536

    /**
     * The default largest file in bytes that the resolver of `${file:…}` reads; a larger one is refused before it is
     * read.
     *
     * @since 1.0.0
     */
    public const val MAX_SECRET_SIZE: Long = 65_536L

    /**
     * The ceiling of the largest file of a secret.
     *
     * @since 1.0.0
     */
    public const val HARD_SECRET_SIZE: Long = 1_048_576L

    /**
     * The most items one collection opens; further items are refused and reported.
     *
     * @since 1.0.0
     */
    public const val MAX_COLLECTION_ITEMS: Int = 1_024

    /**
     * The longest name of an item of a collection, such as `staging`.
     *
     * @since 1.0.0
     */
    public const val MAX_ITEM_NAME_LENGTH: Int = 64

    /**
     * The longest label of a backup.
     *
     * @since 1.0.0
     */
    public const val MAX_LABEL_LENGTH: Int = 128

    /**
     * The most configurations and collections one store holds open at a time.
     *
     * @since 1.0.0
     */
    public const val MAX_OPEN: Int = 4_096

    /**
     * The most scopes one opening declares.
     *
     * @since 1.0.0
     */
    public const val MAX_SCOPES: Int = 16

    /**
     * The most profiles one opening activates.
     *
     * @since 1.0.0
     */
    public const val MAX_PROFILES: Int = 16

    /**
     * The most names a store tries when it moves a corrupt resource aside.
     *
     * @since 1.0.0
     */
    public const val MAX_QUARANTINE_ATTEMPTS: Int = 16

    /**
     * How long a store waits for a lock of its storage by default.
     *
     * @since 1.0.0
     */
    public val DEFAULT_LOCK_TIMEOUT: Duration = 10.seconds

    /**
     * The longest a store may wait for a lock of its storage.
     *
     * @since 1.0.0
     */
    public val MAX_LOCK_TIMEOUT: Duration = 5.minutes
}
