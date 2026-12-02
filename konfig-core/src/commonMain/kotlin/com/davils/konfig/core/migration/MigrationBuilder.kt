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

package com.davils.konfig.core.migration

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlinx.serialization.KSerializer

/**
 * Declares the [Migration] from version [from] to the next one inside `migration(from) { }`: exactly one [up] step
 * and at most one [down] step.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class MigrationBuilder internal constructor(private val from: Int) : ValidatingBuilder<Migration>() {
    private var upward: MigrationStep? = null

    private var downward: MigrationStep? = null

    private var ups: Int = 0

    private var downs: Int = 0

    override val subject: String get() = "configuration migration"

    /**
     * Declares how a text of version `from` becomes one of the next version.
     *
     * @param step the edit of the whole text.
     * @since 1.0.0
     */
    public fun up(step: NodeEditor.() -> Unit) {
        checkOpen()
        upward = MigrationStep { editor -> editor.step() }
        ups += 1
    }

    /**
     * Declares how a text of the next version becomes one of version `from` again. Without it, no text can be
     * downgraded across this migration.
     *
     * @param step the edit of the whole text.
     * @since 1.0.0
     */
    public fun down(step: NodeEditor.() -> Unit) {
        checkOpen()
        downward = MigrationStep { editor -> editor.step() }
        downs += 1
    }

    internal fun <Old, New> typed(
        old: KSerializer<Old>,
        new: KSerializer<New>,
        up: (Old) -> New,
        down: ((New) -> Old)?,
    ) {
        upward = MigrationStep { editor -> editor.replaceTyped(old, new, up) }
        ups += 1
        downward = down?.let { back -> MigrationStep { editor -> editor.replaceTyped(new, old, back) } }
        downs += listOfNotNull(down).size
    }

    override fun assemble(): Migration =
        Migration(from = from, up = upward ?: MigrationStep { }, down = downward, ups = ups, downs = downs)
}
