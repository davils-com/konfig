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

package com.davils.konfig.store.storage

/**
 * The result of [ConfigStorage.read].
 *
 * @since 1.0.0
 */
public sealed interface ResourceRead {
    /**
     * The resource exists.
     *
     * Its [toString] never shows the text, which may hold secrets.
     *
     * @property text the text.
     * @property stamp the stamp of the text last written to the resource.
     * @since 1.0.0
     */
    public class Present(public val text: String, public val stamp: ResourceStamp) : ResourceRead {
        private val facts: List<Any> get() = listOf(text, stamp)

        override fun equals(other: Any?): Boolean = other is Present && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Present(stamp=$stamp)"
    }

    /**
     * The resource does not exist.
     *
     * @since 1.0.0
     */
    public object Absent : ResourceRead {
        override fun toString(): String = "Absent"
    }

    /**
     * The resource is larger than the read allows and was not read.
     *
     * @property size the size the storage reported, in bytes.
     * @since 1.0.0
     */
    public class TooLarge(public val size: Long) : ResourceRead {
        private val facts: List<Any> get() = listOf(size)

        override fun equals(other: Any?): Boolean = other is TooLarge && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "TooLarge($size)"
    }

    /**
     * The read failed.
     *
     * @property failure why.
     * @since 1.0.0
     */
    public class Failed(public val failure: StorageFailure) : ResourceRead {
        private val facts: List<Any> get() = listOf(failure)

        override fun equals(other: Any?): Boolean = other is Failed && facts == other.facts

        override fun hashCode(): Int = facts.hashCode()

        override fun toString(): String = "Failed($failure)"
    }
}
