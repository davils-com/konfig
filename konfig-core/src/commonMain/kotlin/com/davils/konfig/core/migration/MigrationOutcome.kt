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

import com.davils.kaml.core.node.YamlNode
import com.davils.konfig.core.diagnostic.ConfigDiagnostic

/**
 * The result of [MigrationChain.migrate].
 *
 * @since 1.0.0
 */
public sealed interface MigrationOutcome {
    /**
     * Every step succeeded.
     *
     * @property content the migrated content.
     * @since 1.0.0
     */
    public class Migrated internal constructor(public val content: YamlNode) : MigrationOutcome {
        private val facts: List<Any> get() = listOf(content)

        override fun equals(other: Any?): Boolean = other is Migrated && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Migrated(${content.kind})"
    }

    /**
     * A step failed or none leads to the target; the content stays as it was.
     *
     * @property diagnostic what went wrong, with a code of [com.davils.konfig.core.ConfigurationViolationCodes].
     * @since 1.0.0
     */
    public class Failed internal constructor(public val diagnostic: ConfigDiagnostic) : MigrationOutcome {
        private val facts: List<Any> get() = listOf(diagnostic)

        override fun equals(other: Any?): Boolean = other is Failed && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Failed(${diagnostic.code})"
    }
}
