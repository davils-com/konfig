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

import com.davils.konfig.core.change.ConfigChange
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList

/**
 * What a collector of [Config.changes] receives.
 *
 * @since 1.0.0
 */
public sealed interface ConfigUpdate {
    /**
     * Values changed, by one write or one reload.
     *
     * @since 1.0.0
     */
    public class Changed internal constructor(changes: List<ConfigChange>) : ConfigUpdate {
        /**
         * The changes.
         *
         * @since 1.0.0
         */
        public val changes: List<ConfigChange> = changes.immutableList()

        override fun equals(other: Any?): Boolean = other is Changed && changes == other.changes

        override fun hashCode(): Int = changes.hashCode()

        override fun toString(): String = "Changed(${changes.size})"
    }

    /**
     * The collector fell behind by more than [ConfigStoreConfiguration.changeBuffer] updates, which were dropped; it
     * reads [Config.value] again.
     *
     * @since 1.0.0
     */
    public object Resynchronized : ConfigUpdate {
        override fun toString(): String = "Resynchronized"
    }
}
