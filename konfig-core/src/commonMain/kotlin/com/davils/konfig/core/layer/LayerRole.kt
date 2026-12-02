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

package com.davils.konfig.core.layer

/**
 * The part a [ConfigLayer] plays in a resolution.
 *
 * A resolution merges the layers in this order: [Defaults] beneath everything, then [Include], [Root] and
 * [Profile] layers in the order they are handed over, so that a store lists them scope by scope. [Environment] and
 * [Override] layers are not merged: each sets its value at its pointer after the merge, in the order handed over,
 * so they always win.
 *
 * @since 1.0.0
 */
public enum class LayerRole {
    /**
     * Defaults the application ships, beneath every text.
     *
     * @since 1.0.0
     */
    Defaults,

    /**
     * A text included by another one with `$include`.
     *
     * @since 1.0.0
     */
    Include,

    /**
     * The main text of a scope.
     *
     * @since 1.0.0
     */
    Root,

    /**
     * The text of an active profile of a scope.
     *
     * @since 1.0.0
     */
    Profile,

    /**
     * An environment variable.
     *
     * @since 1.0.0
     */
    Environment,

    /**
     * An override the application set.
     *
     * @since 1.0.0
     */
    Override,
}
