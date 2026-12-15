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

package com.davils.konfig.catalog

import com.davils.konfig.catalog.internal.TypeNames
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.text.SafeText

/**
 * The outcome of [ExportPlan.write].
 *
 * @since 1.0.0
 */
public sealed interface CatalogWriting {
    /**
     * Every file was written.
     *
     * @param paths see [Written.paths].
     * @since 1.0.0
     */
    public class Written internal constructor(paths: List<String>) : CatalogWriting {
        /**
         * The paths written, in their order.
         *
         * @since 1.0.0
         */
        public val paths: List<String> = paths.immutableList()

        override fun equals(other: Any?): Boolean = other is Written && paths == other.paths

        override fun hashCode(): Int = paths.hashCode()

        override fun toString(): String = "Written(files=${paths.size})"
    }

    /**
     * The plan was refused, so nothing was written.
     *
     * @since 1.0.0
     */
    public object Refused : CatalogWriting {
        override fun toString(): String = "Refused"
    }

    /**
     * The target failed at [path]; the files before it are written, the rest, `versions.lock` included, are not.
     *
     * @property path the path the target failed at.
     * @param written see [Failed.written].
     * @property cause what the target threw.
     * @since 1.0.0
     */
    public class Failed internal constructor(
        public val path: String,
        written: List<String>,
        public val cause: Throwable,
    ) : CatalogWriting {
        /**
         * The paths written before the failure, in their order.
         *
         * @since 1.0.0
         */
        public val written: List<String> = written.immutableList()

        /**
         * Returns the path and the type of the cause, never its message.
         *
         * @return the description.
         * @since 1.0.0
         */
        override fun toString(): String =
            "Failed(${SafeText.quoted(path)}, written=${written.size}, ${TypeNames.nameOf(cause).orEmpty()})"
    }
}
