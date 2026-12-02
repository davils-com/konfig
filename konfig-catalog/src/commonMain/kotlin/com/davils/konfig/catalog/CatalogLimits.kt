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

package com.davils.konfig.catalog

/**
 * The upper bounds a [ConfigCatalog], the `versions.lock` and the previous schemas of a catalog are held to.
 *
 * Every limit is checked before work that grows with the input; a declaration or a text beyond a limit is refused and
 * reported, never truncated silently. Raising a limit is a compatible change, lowering one a breaking change.
 *
 * @since 1.0.0
 */
public object CatalogLimits {
    /**
     * The most entries of one catalog.
     *
     * @since 1.0.0
     */
    public const val MAX_ENTRIES: Int = 1_024

    /**
     * The most retired ids of one catalog.
     *
     * @since 1.0.0
     */
    public const val MAX_RETIRED: Int = 1_024

    /**
     * The longest name of the application of a catalog.
     *
     * @since 1.0.0
     */
    public const val MAX_APPLICATION_LENGTH: Int = 64

    /**
     * The longest name of the owner of an entry.
     *
     * @since 1.0.0
     */
    public const val MAX_OWNER_LENGTH: Int = 128

    /**
     * The longest location of an entry in UTF-16 code units.
     *
     * @since 1.0.0
     */
    public const val MAX_LOCATION_LENGTH: Int = 1_024

    /**
     * The longest `versions.lock` in UTF-16 code units; [previousCatalog] reads at most one byte more.
     *
     * @since 1.0.0
     */
    public const val MAX_LOCK_SIZE: Int = 4_194_304

    /**
     * The most lines of a `versions.lock`, comments included.
     *
     * @since 1.0.0
     */
    public const val MAX_LOCK_LINES: Int = 32_768

    /**
     * The longest line of a `versions.lock` in UTF-16 code units, without its line break.
     *
     * @since 1.0.0
     */
    public const val MAX_LOCK_LINE_LENGTH: Int = 256

    /**
     * The most problems reported for one `versions.lock`; reading stops after them with one more problem
     * [CatalogViolationCodes.LOCK_TOO_MANY_PROBLEMS].
     *
     * @since 1.0.0
     */
    public const val MAX_LOCK_PROBLEMS: Int = 100

    /**
     * The longest previous schema in UTF-16 code units; [previousCatalog] reads at most one byte more.
     *
     * @since 1.0.0
     */
    public const val MAX_SCHEMA_SIZE: Int = 4_194_304

    /**
     * The most previous schemas a [CatalogPrevious] holds.
     *
     * @since 1.0.0
     */
    public const val MAX_PREVIOUS_SCHEMAS: Int = MAX_ENTRIES

    /**
     * The most UTF-16 code units of one escaped text in the Markdown documentation, such as a description or a
     * default; a longer text is shortened and marked with the number of characters left out.
     *
     * @since 1.0.0
     */
    public const val MAX_DOCUMENTED_LENGTH: Int = 1_024
}
