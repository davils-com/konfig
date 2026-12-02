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

package com.davils.konfig.core

/**
 * The keywords a configuration adds to the JSON Schema of its model, in [ConfigDefinition.schema], next to the
 * keywords of JSON Schema itself. Their names never change once released.
 *
 * @since 1.0.0
 */
public object ConfigSchemaKeywords {
    /**
     * `x-konfig-secret: true` on a property that holds a [com.davils.konfig.core.secret.Secret], directly
     * or as the items of a list or the values of a map.
     *
     * @since 1.0.0
     */
    public const val SECRET: String = "x-konfig-secret"

    /**
     * `x-konfig-requires-restart: true` on a property marked with
     * [com.davils.konfig.core.restart.RequiresRestart].
     *
     * @since 1.0.0
     */
    public const val REQUIRES_RESTART: String = "x-konfig-requires-restart"

    /**
     * `x-konfig-merge` on a list that merges across layers: [MERGE_APPEND] for
     * [com.davils.konfig.core.annotation.MergeAppend], or a mapping with [MERGE_BY_KEY] naming the key of
     * [com.davils.konfig.core.annotation.MergeByKey].
     *
     * @since 1.0.0
     */
    public const val MERGE: String = "x-konfig-merge"

    /**
     * The value of [MERGE] for a list that appends.
     *
     * @since 1.0.0
     */
    public const val MERGE_APPEND: String = "append"

    /**
     * The key of the mapping of [MERGE] for a list that merges by key, such as `x-konfig-merge: {by-key: name}`.
     *
     * @since 1.0.0
     */
    public const val MERGE_BY_KEY: String = "by-key"
}
