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

import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.konfig.core.change.ConfigChangeCause
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.store.internal.FailureReasons
import com.davils.konfig.store.internal.VersionStep
import com.davils.konfig.store.storage.StorageFailure

/**
 * What happened to a configuration of a store, published on the konfetti topic [TOPIC] of the event bus the store
 * was built with.
 *
 * Events show the id of the definition, names of resources, numbers, causes, simple type names and findings only,
 * never a value or a text. The message of a finding of the validation of an application is what the application wrote,
 * so it may show a value; the log leaves it out. A path shows the keys of a map and unknown keys as they are, so a
 * secret must never be a key.
 *
 * @property definition the id of the definition.
 * @since 1.0.0
 */
public sealed class ConfigEvent(public val definition: String) : Event {
    /**
     * A configuration was opened.
     *
     * @property resources how many resources it read.
     * @since 1.0.0
     */
    public class Opened internal constructor(
        definition: String,
        public val resources: Int,
        private val versions: VersionStep,
    ) : ConfigEvent(definition) {
        /**
         * The version of the definition it was opened with.
         *
         * @since 2.2.0
         */
        public val version: Int = versions.to

        /**
         * The older versions of resources that were migrated to [version] only in memory, in ascending order, because
         * their texts could not be written. A migration that was written is told by [Written] instead.
         *
         * @since 2.2.0
         */
        public val migratedFrom: List<Int> = versions.from

        override fun toString(): String = "Opened($definition, resources=$resources, $versions)"
    }

    /**
     * A configuration could not be opened.
     *
     * @property outcome the simple name of the [Opening], such as `Corrupt`.
     * @since 1.0.0
     */
    public class OpenFailed internal constructor(
        definition: String,
        public val outcome: String,
        reasons: FailureReasons = FailureReasons.NONE,
    ) : ConfigEvent(definition) {
        /**
         * What rejected it, each finding with its rule and its path; empty if it failed for another reason.
         *
         * @since 2.2.0
         */
        public val diagnostics: List<ConfigDiagnostic> = reasons.diagnostics

        /**
         * Why the storage failed, or `null` if it did not.
         *
         * @since 2.2.0
         */
        public val failure: StorageFailure? = reasons.failure

        override fun toString(): String = "OpenFailed($definition, $outcome)"
    }

    /**
     * Resources of a configuration were written.
     *
     * @property cause why.
     * @property resources how many.
     * @since 1.0.0
     */
    public class Written internal constructor(
        definition: String,
        public val cause: ConfigChangeCause,
        public val resources: Int,
        private val versions: VersionStep,
    ) : ConfigEvent(definition) {
        /**
         * The version the write was made for: the version of the definition, or the older one of a downgrade. A text
         * that was restored keeps the version it had and is migrated by the next write.
         *
         * @since 2.2.0
         */
        public val version: Int = versions.to

        /**
         * The versions the written texts had before this write migrated them to [version], in ascending order; empty
         * if it migrated none of them.
         *
         * @since 2.2.0
         */
        public val migratedFrom: List<Int> = versions.from

        override fun toString(): String = "Written($definition, $cause, resources=$resources, $versions)"
    }

    /**
     * A write failed, conflicted or was rejected; nothing was written.
     *
     * Since 2.2.0 this also tells an update, a reset or a downgrade that validation, a policy or a missing migration
     * rejected, with the outcome `Rejected`.
     *
     * @property outcome `conflict`, `Rejected` or the name of the [StorageFailure].
     * @since 1.0.0
     */
    public class WriteFailed internal constructor(
        definition: String,
        public val outcome: String,
        reasons: FailureReasons = FailureReasons.NONE,
    ) : ConfigEvent(definition) {
        /**
         * What rejected it, each finding with its rule and its path; empty if it failed for another reason.
         *
         * @since 2.2.0
         */
        public val diagnostics: List<ConfigDiagnostic> = reasons.diagnostics

        /**
         * Why the storage failed, or `null` if it did not.
         *
         * @since 2.2.0
         */
        public val failure: StorageFailure? = reasons.failure

        override fun toString(): String = "WriteFailed($definition, $outcome)"
    }

    /**
     * A configuration read its resources again and some values changed.
     *
     * @property changes how many values changed.
     * @since 1.0.0
     */
    public class Reloaded internal constructor(definition: String, public val changes: Int) :
        ConfigEvent(definition) {
        override fun toString(): String = "Reloaded($definition, changes=$changes)"
    }

    /**
     * A reload failed; the configuration keeps its last good value and reports itself degraded.
     *
     * @property outcome the simple name of what failed, such as `Corrupt`.
     * @since 1.0.0
     */
    public class ReloadFailed internal constructor(
        definition: String,
        public val outcome: String,
        reasons: FailureReasons = FailureReasons.NONE,
    ) : ConfigEvent(definition) {
        /**
         * What rejected it, each finding with its rule and its path; empty if it failed for another reason.
         *
         * @since 2.2.0
         */
        public val diagnostics: List<ConfigDiagnostic> = reasons.diagnostics

        /**
         * Why the storage failed, or `null` if it did not.
         *
         * @since 2.2.0
         */
        public val failure: StorageFailure? = reasons.failure

        override fun toString(): String = "ReloadFailed($definition, $outcome)"
    }

    /**
     * A corrupt resource was moved aside.
     *
     * @property resource the name of the resource.
     * @property quarantine the name it was moved to.
     * @since 1.0.0
     */
    public class Quarantined internal constructor(
        definition: String,
        public val resource: String,
        public val quarantine: String,
    ) : ConfigEvent(definition) {
        override fun toString(): String = "Quarantined($definition, $resource, $quarantine)"
    }

    /**
     * A journal of an interrupted write was found and settled.
     *
     * @property outcome `Completed` if the write had committed, `RolledBack` if it was undone, `Conflicted` if a
     * resource was changed by someone else meanwhile, so that it was left alone and the journal set aside.
     * @since 1.0.0
     */
    public class Recovered internal constructor(definition: String, public val outcome: String) :
        ConfigEvent(definition) {
        override fun toString(): String = "Recovered($definition, $outcome)"
    }

    /**
     * A damaged manifest of a history was set aside; the kept texts stay until it is removed.
     *
     * @since 1.0.0
     */
    public class ManifestQuarantined internal constructor(definition: String) : ConfigEvent(definition) {
        override fun toString(): String = "ManifestQuarantined($definition)"
    }

    /**
     * A snapshot was not kept, because the manifest of the history would exceed
     * [StoreLimits.MAX_MANIFEST_LENGTH] even after its retention dropped what it may; the write itself went through.
     *
     * @property code the code of the refusal, [StoreViolationCodes.MANIFEST_TOO_LARGE].
     * @since 1.0.0
     */
    public class SnapshotRefused internal constructor(definition: String, public val code: String) :
        ConfigEvent(definition) {
        override fun toString(): String = "SnapshotRefused($definition, $code)"
    }

    /**
     * Coalesced changes were dropped because their write failed; the configuration shows the stored values again
     * and is degraded until its next successful write. [Config.flush] returns the failure.
     *
     * @property outcome the simple name of the [ConfigResult] of the failed write, such as `Failed`.
     * @since 1.0.0
     */
    public class PendingDropped internal constructor(definition: String, public val outcome: String) :
        ConfigEvent(definition) {
        override fun toString(): String = "PendingDropped($definition, $outcome)"
    }

    /**
     * A snapshot was restored.
     *
     * @property snapshot the id of the snapshot.
     * @since 1.0.0
     */
    public class Restored internal constructor(definition: String, public val snapshot: String) :
        ConfigEvent(definition) {
        override fun toString(): String = "Restored($definition, $snapshot)"
    }

    /**
     * A configuration was closed.
     *
     * @since 1.0.0
     */
    public class Closed internal constructor(definition: String) : ConfigEvent(definition) {
        override fun toString(): String = "Closed($definition)"
    }

    /**
     * The topic of the events of a store.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The key of the topic `konfig`, which a store declares on its event bus if it is not declared
         * yet.
         *
         * @since 1.0.0
         */
        public val TOPIC: TopicKey<ConfigEvent> = TopicKey("konfig")
    }
}
