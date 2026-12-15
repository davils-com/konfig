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

package com.davils.konfig.core.migration

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kaml.serialization.YamlFormat
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.internal.NodePaths
import com.davils.konfig.core.internal.TypeNames
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.failure.isolated
import com.davils.kore.core.validation.violation.Severity
import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The migrations of a definition, ordered from the oldest version to the current [version].
 *
 * A chain migrates the content of a text step by step, upwards with the `up` steps and downwards with the `down`
 * steps. A downgrade is possible only across steps that are all reversible; [isReversible] says whether that holds
 * for the whole chain. A step that fails, throws or would move values out of the fragment of an include fails the
 * whole migration, and the content stays as it was; a cancellation is passed on.
 *
 * @property version the current version of the definition.
 * @since 1.0.0
 */
public class MigrationChain internal constructor(
    migrations: List<Migration>,
    public val version: Int,
    private val format: YamlFormat,
) {
    /**
     * The migrations, ordered by [Migration.from].
     *
     * @since 1.0.0
     */
    public val migrations: List<Migration> = migrations.sortedBy(Migration::from).immutableList()

    /**
     * The oldest version a text may have, the [version] itself if there are no migrations.
     *
     * @since 1.0.0
     */
    public val oldest: Int = this.migrations.firstOrNull()?.from ?: version

    /**
     * Whether every migration has a way back, so that a text of the current version can be downgraded to every
     * older one.
     *
     * @since 1.0.0
     */
    public val isReversible: Boolean = this.migrations.all(Migration::isReversible)

    private val byOrigin: Map<Int, Migration> = this.migrations.associateBy(Migration::from)

    /**
     * Returns whether a text of version [from] can be migrated to version [to].
     *
     * @param from the version of the text.
     * @param to the version it should have.
     * @return `true` if every step on the way exists and, for a downgrade, is reversible.
     * @since 1.0.0
     */
    public fun canReach(from: Int, to: Int): Boolean = pathOf(from, to) is Path.Found

    /**
     * Migrates [content] of version [from] to version [to].
     *
     * @param content the content of a text, without its `$version` and `$include`.
     * @param from the version of the content.
     * @param to the version it should have.
     * @param at where the content lies in the whole configuration, for a text included at a pointer; the steps see
     * the content at that place, and a step that moves a value out of it fails the migration.
     * @return the migrated content, or why it could not be migrated.
     * @since 1.0.0
     */
    public fun migrate(content: YamlNode, from: Int, to: Int, at: JsonPointer = JsonPointer.ROOT): MigrationOutcome {
        val path = pathOf(from, to)
        val found = path as? Path.Found ?: return refused(path = path, from = from, to = to, at = at)
        val start: MigrationOutcome = MigrationOutcome.Migrated(NodePaths.wrapped(content, at))
        return finished(found.steps.fold(start) { outcome, step -> stepped(outcome, step, at) }, at)
    }

    private fun finished(walked: MigrationOutcome, at: JsonPointer): MigrationOutcome {
        val migrated = walked as? MigrationOutcome.Migrated ?: return walked
        return unwrapped(migrated.content, at)
    }

    private fun pathOf(from: Int, to: Int): Path {
        val isKnown = from in oldest..version && to in oldest..version
        if (!isKnown) return Path.Missing
        val isUpward = from <= to
        val origins = (from until to).toList().takeIf { isUpward } ?: (from - 1 downTo to).toList()
        val chosen = origins.map { origin -> byOrigin.getValue(origin) }
        val steps = chosen.mapNotNull { migration -> stepOf(migration, isUpward) }
        return Path.Found(steps).takeIf { steps.size == chosen.size } ?: Path.Irreversible
    }

    private fun stepOf(migration: Migration, isUpward: Boolean): Step? {
        val action = migration.up.takeIf { isUpward } ?: migration.down ?: return null
        val label = "${migration.from} to ${migration.to}".takeIf { isUpward } ?: "${migration.to} to ${migration.from}"
        return Step(label, action)
    }

    private fun stepped(outcome: MigrationOutcome, step: Step, at: JsonPointer): MigrationOutcome {
        val migrated = outcome as? MigrationOutcome.Migrated ?: return outcome
        return applied(migrated.content, step, at)
    }

    private fun applied(content: YamlNode, step: Step, at: JsonPointer): MigrationOutcome {
        val editor = NodeEditor(content, format)
        val failure = isolated { step.action.applyTo(editor) }.exceptionOrNull()
            ?: return MigrationOutcome.Migrated(editor.node)
        val message = "The migration from version ${step.label} failed with ${nameOf(failure)}"
        return failed(at = at, code = ConfigurationViolationCodes.MIGRATION_FAILED, message = message)
    }

    private fun nameOf(thrown: Throwable): String = TypeNames.nameOf(thrown) ?: UNNAMED

    private fun unwrapped(content: YamlNode, at: JsonPointer): MigrationOutcome {
        val isCrossing = !at.isRoot && !NodePaths.isSkeleton(NodePaths.without(content, at))
        if (isCrossing) {
            return failed(
                at = at,
                code = ConfigurationViolationCodes.MIGRATION_CROSSES_FRAGMENT,
                message = "A migration moved values out of the fragment included at this pointer",
            )
        }
        return MigrationOutcome.Migrated(NodePaths.valueAt(content, at) ?: NodePaths.EMPTY)
    }

    private fun refused(path: Path, from: Int, to: Int, at: JsonPointer): MigrationOutcome {
        val isIrreversible = path == Path.Irreversible
        val code = ConfigurationViolationCodes.IRREVERSIBLE.takeIf { isIrreversible }
            ?: ConfigurationViolationCodes.MIGRATION_FAILED
        val message = "A migration between version $from and $to has no way back".takeIf { isIrreversible }
            ?: "No migration leads from version $from to $to"
        return failed(at = at, code = code, message = message)
    }

    private fun failed(at: JsonPointer, code: ViolationCode, message: String): MigrationOutcome =
        MigrationOutcome.Failed(
            ConfigDiagnostic(pointer = at, code = code, severity = Severity.Error, message = message),
        )

    override fun toString(): String = "MigrationChain(oldest=$oldest, version=$version, isReversible=$isReversible)"

    private sealed interface Path {
        class Found(val steps: List<Step>) : Path

        object Missing : Path

        object Irreversible : Path
    }

    private data class Step(val label: String, val action: MigrationStep)

    private companion object {
        const val UNNAMED: String = "an exception"
    }
}
