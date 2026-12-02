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

@file:OptIn(DavilsInternal::class)

package com.davils.konfig.store

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.change.ConfigChange
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.store.history.ConfigSnapshot
import com.davils.konfig.store.storage.StorageFailure
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The result of a change of a [Config], such as [Config.update].
 *
 * @since 1.0.0
 */
public sealed interface ConfigResult {
    /**
     * The change was written and the configuration holds the new value.
     *
     * @since 1.0.0
     */
    public class Applied internal constructor(
        changes: List<ConfigChange>,
        shadowed: List<JsonPointer>,
        diagnostics: List<ConfigDiagnostic>,
    ) : ConfigResult {
        /**
         * The values that changed.
         *
         * @since 1.0.0
         */
        public val changes: List<ConfigChange> = changes.immutableList()

        /**
         * The written values that a later layer, such as the environment, still overrides.
         *
         * @since 1.0.0
         */
        public val shadowed: List<JsonPointer> = shadowed.immutableList()

        /**
         * The warnings of the write.
         *
         * @since 1.0.0
         */
        public val diagnostics: List<ConfigDiagnostic> = diagnostics.immutableList()

        override fun toString(): String =
            "Applied(changes=${changes.size}, shadowed=${shadowed.size}, diagnostics=${diagnostics.size})"
    }

    /**
     * Nothing had to be written.
     *
     * @since 1.0.0
     */
    public object Unchanged : ConfigResult {
        override fun toString(): String = "Unchanged"
    }

    /**
     * A backup was recorded in the history.
     *
     * @property snapshot the snapshot.
     * @since 1.0.0
     */
    public class Recorded internal constructor(public val snapshot: ConfigSnapshot) : ConfigResult {
        private val facts: List<Any?> get() = listOf(snapshot)

        override fun equals(other: Any?): Boolean = other is Recorded && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Recorded(${snapshot.id})"
    }

    /**
     * The change would leave no valid configuration, or the planner refused it.
     *
     * @since 1.0.0
     */
    public class Rejected internal constructor(diagnostics: List<ConfigDiagnostic>) : ConfigResult {
        /**
         * Why; never with a value.
         *
         * @since 1.0.0
         */
        public val diagnostics: List<ConfigDiagnostic> = diagnostics.immutableList()

        override fun toString(): String = "Rejected(diagnostics=${diagnostics.size})"
    }

    /**
     * Another writer changed a resource meanwhile, also after one retry; nothing was written.
     *
     * @property resource the name of the resource.
     * @since 1.0.0
     */
    public class Conflict internal constructor(public val resource: String) : ConfigResult {
        private val facts: List<Any?> get() = listOf(resource)

        override fun equals(other: Any?): Boolean = other is Conflict && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Conflict($resource)"
    }

    /**
     * The configuration cannot be written: no scope is writable, the storage is read-only, a resource is newer than
     * the definition, or the configuration was downgraded.
     *
     * @property reason a constant description.
     * @since 1.0.0
     */
    public class ReadOnly internal constructor(public val reason: String) : ConfigResult {
        private val facts: List<Any?> get() = listOf(reason)

        override fun equals(other: Any?): Boolean = other is ReadOnly && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "ReadOnly($reason)"
    }

    /**
     * The storage failed; nothing was written, or what was written was rolled back.
     *
     * @property resource the name of the resource that failed, or `null` if none is to blame.
     * @property failure why.
     * @since 1.0.0
     */
    public class Failed internal constructor(public val resource: String?, public val failure: StorageFailure) :
        ConfigResult {
        private val facts: List<Any?> get() = listOf(resource, failure)

        override fun equals(other: Any?): Boolean = other is Failed && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Failed(${resource ?: "store"}, $failure)"
    }

    /**
     * The store refused the operation before it wrote anything, because the journal of the write or the manifest of
     * the history would exceed its limit. A refused manifest refuses only a backup; a write of the configuration
     * whose snapshot does not fit is written without the snapshot and reports [ConfigEvent.SnapshotRefused].
     *
     * @property resource the name of the journal or the manifest in the state area, such as `server/journal`.
     * @property code [StoreViolationCodes.JOURNAL_TOO_LARGE] or [StoreViolationCodes.MANIFEST_TOO_LARGE].
     * @property limit the limit in bytes.
     * @since 1.0.0
     */
    public class LimitExceeded internal constructor(
        public val resource: String,
        public val code: ViolationCode,
        public val limit: Long,
    ) : ConfigResult {
        private val facts: List<Any?> get() = listOf(resource, code, limit)

        override fun equals(other: Any?): Boolean = other is LimitExceeded && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "LimitExceeded($resource, ${code.value}, limit=$limit)"
    }

    /**
     * The configuration is closed.
     *
     * @since 1.0.0
     */
    public object Closed : ConfigResult {
        override fun toString(): String = "Closed"
    }
}
