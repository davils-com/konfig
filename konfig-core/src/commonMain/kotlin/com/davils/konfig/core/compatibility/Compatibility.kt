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

package com.davils.konfig.core.compatibility

/**
 * Whether texts written for an older version of a definition can be read by a newer one, ordered from the
 * mildest to the strictest.
 *
 * @since 1.0.0
 */
public enum class Compatibility {
    /**
     * Every text of the older version is a valid text of the newer one.
     *
     * @since 1.0.0
     */
    Compatible,

    /**
     * Texts of the older version need a migration to the newer one, and one exists.
     *
     * @since 1.0.0
     */
    RequiresMigration,

    /**
     * Texts of the older version cannot be read by the newer one, either because no migration exists or because a
     * change can never be migrated, such as a secret that is no longer a secret.
     *
     * @since 1.0.0
     */
    Breaking,
}
