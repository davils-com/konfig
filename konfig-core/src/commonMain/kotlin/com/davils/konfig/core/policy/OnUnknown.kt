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

package com.davils.konfig.core.policy

/**
 * What a resolution does with a key that is not part of the model.
 *
 * @since 1.0.0
 */
public enum class OnUnknown {
    /**
     * Keeps the key in its text and reports nothing; a migration never loses it.
     *
     * @since 1.0.0
     */
    Keep,

    /**
     * Keeps the key and reports a warning with suggestions of similar keys.
     *
     * @since 1.0.0
     */
    Warn,

    /**
     * Rejects the configuration.
     *
     * @since 1.0.0
     */
    Fail,

    /**
     * Reports a warning and lists the key in the resolution, so that a store removes it from its text.
     *
     * @since 1.0.0
     */
    Drop,
}
