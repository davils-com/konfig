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

package com.davils.konfig.store

/**
 * What a store does with a resource that is no configuration text, such as malformed YAML, when it opens or reloads
 * a configuration.
 *
 * @since 1.0.0
 */
public enum class OnCorrupt {
    /**
     * Opening fails with [Opening.Corrupt] and a reload keeps the last good value; the resource stays as it is.
     *
     * @since 1.0.0
     */
    Fail,

    /**
     * The resource is replaced by the template of the definition, the old text kept in the history.
     *
     * @since 1.0.0
     */
    Reset,

    /**
     * The resource is replaced by its last good text from the history; without one, it fails like [Fail].
     *
     * @since 1.0.0
     */
    Restore,

    /**
     * The resource is moved aside to `<name>.corrupt-<time>.yaml` next to it, and the configuration continues without
     * it.
     *
     * @since 1.0.0
     */
    Quarantine,
}
