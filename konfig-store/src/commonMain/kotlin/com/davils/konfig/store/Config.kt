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
import com.davils.kaml.serialization.YamlFormat
import com.davils.kaml.serialization.yamlFormat
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.history.ConfigSnapshot
import com.davils.konfig.store.internal.Session
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val MASKED: YamlFormat = yamlFormat {
    isDefaultEncoded = true
    hasExplicitNulls = true
}

/**
 * An open configuration of a [ConfigStore]: its live value and the ways to change it, created by [ConfigStore.open].
 *
 * Every change of a configuration runs under its own lock: one at a time, each under the locks of its storage and
 * written through a journal, so that a crash leaves the old or the new texts and never a mix. A change is written
 * as the minimal edit of the texts that hold the values, keeping their comments; a resolved secret is never written,
 * only the reference it came from. A change that another writer made meanwhile is never written over: the
 * configuration reads the storage again and retries once, then reports [ConfigResult.Conflict]. The configuration is
 * safe to use from several coroutines; [changes] are handed out without blocking a writer, and a collector that
 * falls behind receives [ConfigUpdate.Resynchronized] instead of the updates it missed.
 *
 * @since 1.0.0
 */
public class Config<T> internal constructor(private val session: Session<T>) {
    /**
     * The definition of the configuration.
     *
     * @since 1.0.0
     */
    public val definition: ConfigDefinition<T> get() = session.definition

    /**
     * The current value; a value marked [com.davils.konfig.core.restart.RequiresRestart] keeps its value
     * from the opening until [ConfigStore] opens the configuration again, see [pendingRestart].
     *
     * @since 1.0.0
     */
    public val value: StateFlow<T> = session.value

    /**
     * The values whose change waits for a restart.
     *
     * @since 1.0.0
     */
    public val pendingRestart: StateFlow<List<JsonPointer>> = session.pendingRestart

    /**
     * The warnings of the last resolution, such as unknown keys.
     *
     * @since 1.0.0
     */
    public val warnings: StateFlow<List<ConfigDiagnostic>> = session.warnings

    /**
     * The changes of the value from the moment a collector starts, by writes, reloads and changes of the storage;
     * each collector holds at most [ConfigStoreConfiguration.changeBuffer] updates before it receives
     * [ConfigUpdate.Resynchronized]. The flow completes when the configuration is closed.
     *
     * @since 1.0.0
     */
    public val changes: Flow<ConfigUpdate> get() = session.changes

    /**
     * Whether a change can be written now.
     *
     * @since 1.0.0
     */
    public val isWritable: Boolean get() = session.isWritable

    /**
     * Whether the last reload failed, so that [value] is the last good value, or a coalesced write failed and dropped
     * its changes; the latter lasts until the next successful write.
     *
     * @since 1.0.0
     */
    public val isDegraded: Boolean get() = session.isDegraded

    /**
     * Whether [close] was called.
     *
     * @since 1.0.0
     */
    public val isClosed: Boolean get() = session.isClosed

    internal val migratedFrom: List<Int> get() = session.current.migratedFrom

    /**
     * Returns the changes of one part of the value.
     *
     * @param R the type of the part.
     * @param selector picks the part.
     * @return the part, again whenever it changes.
     * @since 1.0.0
     */
    public fun <R> select(selector: (T) -> R): Flow<R> = value.map(selector).distinctUntilChanged()

    /**
     * Returns where the value at [pointer] came from.
     *
     * @param pointer the place of the value.
     * @return the origin, [ConfigOrigin.Default] if no layer set it.
     * @since 1.0.0
     */
    public fun originOf(pointer: JsonPointer): ConfigOrigin = session.current.resolution.origins
        .originOf(pointer)

    /**
     * Returns whether an enforced scope sets the value at [pointer], so that a change of it is refused; a user
     * interface shows such a value without a way to change it.
     *
     * @param pointer the place of the value.
     * @return `true` if it is enforced; `false` for a mapping of which only some keys are.
     * @since 2.1.0
     */
    public fun isEnforced(pointer: JsonPointer): Boolean = session.current.resolution.origins
        .isEnforced(pointer)

    /**
     * Changes the value with [transform] and writes the minimal change to the texts of [scope].
     *
     * @param scope the scope to write to, or `null` for [OpeningOptions.writeTo].
     * @param transform returns the new value from the current one; it may run twice after a conflict.
     * @return the result.
     * @since 1.0.0
     */
    public suspend fun update(scope: ConfigScope? = null, transform: (T) -> T): ConfigResult =
        session.update(scope, transform)

    /**
     * Removes the value at [pointer] from the texts of [scope], so that what lies beneath applies.
     *
     * @param pointer the place of the value.
     * @param scope the scope, or `null` for [OpeningOptions.writeTo].
     * @return the result.
     * @since 1.0.0
     */
    public suspend fun reset(pointer: JsonPointer, scope: ConfigScope? = null): ConfigResult =
        session.reset(pointer, scope)

    /**
     * Reads the storage again; a failure keeps the last good value and marks the configuration degraded.
     *
     * @return [ConfigResult.Applied] with the changes, [ConfigResult.Unchanged], or why the storage holds no valid
     * configuration.
     * @since 1.0.0
     */
    public suspend fun reload(): ConfigResult = session.reload()

    /**
     * Writes the updates that wait under [OpeningBuilder.coalescing] at once.
     *
     * A coalesced write that fails drops its changes, shows the stored values again, publishes
     * [ConfigEvent.PendingDropped] and marks the configuration [isDegraded] until the next successful write; the
     * failure is kept until the next call of this function, which returns it, even if the write fails in the
     * background or an update of another scope triggers it.
     *
     * @return the failure of the last coalesced write that dropped changes since the previous call, otherwise the
     * result of the write, or [ConfigResult.Unchanged] if nothing waits.
     * @since 1.0.0
     */
    public suspend fun flush(): ConfigResult = session.flush()

    /**
     * Returns what the configuration is made of; no secret value appears in it.
     *
     * @return the inspection.
     * @since 1.0.0
     */
    public fun inspect(): ConfigInspection = session.inspection { value -> masked(value) }

    /**
     * Returns the snapshots of the history that keep a resource of this configuration, the newest first.
     *
     * @return the snapshots; empty if the history cannot be read.
     * @since 1.0.0
     */
    public suspend fun history(): List<ConfigSnapshot> = session.history()

    /**
     * Keeps the current texts as a snapshot with [label].
     *
     * @param label the label, 1 to [StoreLimits.MAX_LABEL_LENGTH] characters without control characters.
     * @return [ConfigResult.Recorded] with the snapshot, or why not.
     * @since 1.0.0
     */
    public suspend fun backup(label: String): ConfigResult = session.backup(label)

    /**
     * Writes the texts of [snapshot] back, only the resources of this configuration and only where they changed;
     * the texts it replaces become a snapshot of their own.
     *
     * @param snapshot a snapshot of [history].
     * @return the result.
     * @since 1.0.0
     */
    public suspend fun restore(snapshot: ConfigSnapshot): ConfigResult = session.restore(snapshot)

    /**
     * Restores the texts before the latest change that was not itself a restore.
     *
     * @return the result, [ConfigResult.Unchanged] if the history holds no change.
     * @since 1.0.0
     */
    public suspend fun rollback(): ConfigResult = session.rollback()

    /**
     * Migrates the texts down to version [to] for an older version of the application, through the down steps of
     * the migrations. Afterwards the configuration is read-only until it is opened again.
     *
     * @param to the older version.
     * @return the result; [ConfigResult.Rejected] with the code `irreversible` if a migration on the way has no
     * down step.
     * @since 1.0.0
     */
    public suspend fun downgrade(to: Int): ConfigResult = session.downgrade(to)

    /**
     * Writes what waits, stops following the storage and ends [changes]; closing again does nothing.
     *
     * @since 1.0.0
     */
    public suspend fun close() {
        session.close()
    }

    internal fun owns(candidate: Session<*>): Boolean = session === candidate

    internal suspend fun erase(): ConfigResult = session.erase()

    internal suspend fun created(): ConfigResult = session.create()

    override fun toString(): String = "Config(${session.definition.id}, isClosed=$isClosed)"

    private fun masked(value: T): String = MASKED.encodeToString(session.definition.serializer, value)
}
