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

/**
 * Why a storage could not do what a store asked.
 *
 * @since 1.0.0
 */
public enum class StorageFailure {
    /**
     * A lock was not granted within its timeout.
     *
     * @since 1.0.0
     */
    Locked,

    /**
     * A resource, a key or a value is larger than a limit allows.
     *
     * @since 1.0.0
     */
    TooLarge,

    /**
     * More resources or keys than a limit allows.
     *
     * @since 1.0.0
     */
    TooMany,

    /**
     * The quota of the storage is used up, such as the quota of Web Storage of an origin.
     *
     * @since 1.0.0
     */
    QuotaExceeded,

    /**
     * The storage, or the place of the resource, is read-only.
     *
     * @since 1.0.0
     */
    ReadOnly,

    /**
     * The storage cannot do this at all, such as locking where its backend has no locks.
     *
     * @since 1.0.0
     */
    Unsupported,

    /**
     * The rules of the storage deny the operation.
     *
     * @since 1.0.0
     */
    AccessDenied,

    /**
     * The storage is not available right now, such as Web Storage outside a browser or a closed file system.
     *
     * @since 1.0.0
     */
    Unavailable,

    /**
     * What the storage holds is damaged, such as a text that is no UTF-8 or the keys of a resource that do not add up.
     *
     * @since 1.0.0
     */
    Corrupt,

    /**
     * The store refused a write because the journal or the manifest of a history it needs would exceed its limit,
     * [com.davils.konfig.store.StoreLimits.MAX_JOURNAL_LENGTH] or
     * [com.davils.konfig.store.StoreLimits.MAX_MANIFEST_LENGTH]; nothing was written.
     *
     * @since 1.0.0
     */
    LimitExceeded,

    /**
     * The storage failed for another reason.
     *
     * @since 1.0.0
     */
    Failed,
}
