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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText

/**
 * Where a value of a configuration came from.
 *
 * Only a [Document] is trusted to hold a secret reference such as `${env:DATABASE_PASSWORD}`; the same text from the
 * environment or an override stays text and is reported, and a [Remote] value never sets a secret at all.
 *
 * @since 1.0.0
 */
public sealed interface ConfigOrigin {
    /**
     * The defaults of the model or the ones the application handed over.
     *
     * @since 1.0.0
     */
    public object Default : ConfigOrigin {
        override fun toString(): String = "Default"
    }

    /**
     * A configuration text a store read, such as a file or the value of a key in a key-value storage.
     *
     * @property name the name of the text, as the store shows it, such as `user/server.yaml`.
     * @property scope the scope the text belongs to.
     * @property profile the profile the text belongs to, or `null` for the text of the scope itself.
     * @since 1.0.0
     */
    public class Document(
        public val name: String,
        public val scope: ConfigScope,
        public val profile: String? = null,
    ) : ConfigOrigin {
        private val facts: List<Any?> get() = listOf(name, scope, profile)

        override fun equals(other: Any?): Boolean = other is Document && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String {
            val shownProfile = profile?.let { found -> ", profile=${SafeText.quoted(found)}" }.orEmpty()
            return "Document(${SafeText.quoted(name)}, scope=$scope$shownProfile)"
        }
    }

    /**
     * An environment variable.
     *
     * @property variable the name of the variable; its value is never shown.
     * @since 1.0.0
     */
    public class Environment(public val variable: String) : ConfigOrigin {
        private val facts: List<String> get() = listOf(variable)

        override fun equals(other: Any?): Boolean = other is Environment && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Environment(${SafeText.quoted(variable)})"
    }

    /**
     * An override the application set, such as from an argument of its command line.
     *
     * @since 1.0.0
     */
    public object Override : ConfigOrigin {
        override fun toString(): String = "Override"
    }

    /**
     * A merge patch a control plane pushed, read by [ConfigLayers.json][com.davils.konfig.core.layer.ConfigLayers.json].
     *
     * @property source the name of the source, such as the name of the configuration object of the control plane;
     * it is shown escaped.
     * @property revision the revision of the patch at its source, such as its generation.
     * @since 1.1.0
     */
    public class Remote(public val source: String, public val revision: Long) : ConfigOrigin {
        private val facts: List<Any> get() = listOf(source, revision)

        override fun equals(other: Any?): Boolean = other is Remote && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Remote(${SafeText.quoted(source)}, revision=$revision)"
    }
}
