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

package com.davils.konfig.core.origin

import com.davils.konfig.core.ConfigurationLimits
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.naming.NameRule
import com.davils.kore.core.naming.nameRule
import com.davils.kore.core.text.SafeText
import kotlin.jvm.JvmInline

/**
 * A scope of configuration texts, such as the texts of the system, of the user or of a workspace. A store reads the
 * scopes in the order the application declares them, so a later scope wins over an earlier one.
 *
 * @property name the name, a lower-case kebab name such as `user` of at most [ConfigurationLimits.MAX_NAME_LENGTH]
 * characters.
 * @throws IllegalArgumentException if [name] breaks that rule; the message shows the name escaped.
 * @since 1.0.0
 */
@JvmInline
public value class ConfigScope(public val name: String) {
    init {
        require(RULE.matches(name)) { "${SafeText.quoted(name)} is no lower-case kebab name of a scope" }
    }

    override fun toString(): String = name

    /**
     * The common scopes.
     *
     * @since 1.0.0
     */
    public companion object {
        private val RULE: NameRule = nameRule {
            maxLength = ConfigurationLimits.MAX_NAME_LENGTH
            example = "user"
        }

        /**
         * The texts shared by every user of a machine.
         *
         * @since 1.0.0
         */
        public val System: ConfigScope = ConfigScope("system")

        /**
         * The texts of one user.
         *
         * @since 1.0.0
         */
        public val User: ConfigScope = ConfigScope("user")

        /**
         * The texts of one workspace or project.
         *
         * @since 1.0.0
         */
        public val Workspace: ConfigScope = ConfigScope("workspace")
    }
}
