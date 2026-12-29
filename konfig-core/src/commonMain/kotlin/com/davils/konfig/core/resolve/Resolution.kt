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

package com.davils.konfig.core.resolve

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.layer.ConfigOrigins
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.collection.immutableSet
import kotlin.time.Duration

/**
 * The result of [ConfigResolver.resolve].
 *
 * @since 1.0.0
 */
public sealed interface Resolution<out T> {
    /**
     * Everything that was found, errors and warnings, without any value.
     *
     * @since 1.0.0
     */
    public val diagnostics: List<ConfigDiagnostic>

    /**
     * The merged layers and which layer set which value.
     *
     * @since 1.0.0
     */
    public val origins: ConfigOrigins

    /**
     * The configuration is valid.
     *
     * @param T the type of the model.
     * @property value the decoded and validated value, with every secret reference resolved.
     * @property origins see [Resolution.origins].
     * @param diagnostics see [Resolution.diagnostics].
     * @param leases how long each resolved secret stays valid.
     * @param unknown the pointers of the keys the model does not know.
     * @param plaintext the documents that hold a secret in plain text.
     * @since 1.0.0
     */
    public class Resolved<out T> internal constructor(
        public val value: T,
        override val origins: ConfigOrigins,
        diagnostics: List<ConfigDiagnostic>,
        leases: Map<JsonPointer, Duration>,
        unknown: List<JsonPointer>,
        plaintext: Set<ConfigOrigin.Document>,
    ) : Resolution<T> {
        override val diagnostics: List<ConfigDiagnostic> = diagnostics.immutableList()

        /**
         * How long each resolved secret stays valid, by its pointer; a store resolves again before the first lease
         * ends.
         *
         * @since 1.0.0
         */
        public val leases: Map<JsonPointer, Duration> = leases.immutableMap()

        /**
         * The keys that are not part of the model, which a store removes under [com.davils.konfig.core.policy.OnUnknown.Drop].
         *
         * @since 1.0.0
         */
        public val unknown: List<JsonPointer> = unknown.immutableList()

        /**
         * The texts that hold a secret in plain text, which a store protects like secrets.
         *
         * @since 1.0.0
         */
        public val plaintext: Set<ConfigOrigin.Document> = plaintext.immutableSet()

        /**
         * The merged tree as the texts hold it, with every secret reference unresolved; never the resolved value.
         *
         * @since 1.0.0
         */
        public val node: YamlNode get() = origins.node

        override fun toString(): String = "Resolved(diagnostics=${diagnostics.size}, leases=${leases.size})"
    }

    /**
     * The configuration is not valid.
     *
     * @property origins see [Resolution.origins].
     * @since 1.0.0
     */
    public class Rejected internal constructor(
        diagnostics: List<ConfigDiagnostic>,
        override val origins: ConfigOrigins,
    ) : Resolution<Nothing> {
        override val diagnostics: List<ConfigDiagnostic> = diagnostics.immutableList()

        override fun toString(): String = "Rejected(diagnostics=${diagnostics.size})"
    }
}
