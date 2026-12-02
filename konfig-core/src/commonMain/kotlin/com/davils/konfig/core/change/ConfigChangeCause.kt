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

package com.davils.konfig.core.change

/**
 * Why a configuration changed.
 *
 * @since 1.0.0
 */
public enum class ConfigChangeCause {
    /**
     * A missing text was created.
     *
     * @since 1.0.0
     */
    Created,

    /**
     * The application updated a value.
     *
     * @since 1.0.0
     */
    Updated,

    /**
     * The application reset a value to what lies beneath.
     *
     * @since 1.0.0
     */
    Reset,

    /**
     * A text changed outside the application and was read again.
     *
     * @since 1.0.0
     */
    Reloaded,

    /**
     * A secret was resolved again after its lease ended.
     *
     * @since 1.0.0
     */
    Renewed,

    /**
     * A text was migrated to the current version.
     *
     * @since 1.0.0
     */
    Migrated,

    /**
     * The texts were migrated to an older version.
     *
     * @since 1.0.0
     */
    Downgraded,

    /**
     * An earlier state was restored.
     *
     * @since 1.0.0
     */
    Restored,

    /**
     * Rejected values or unknown keys were removed by a policy.
     *
     * @since 1.0.0
     */
    Repaired,
}
