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
 * The paths of the files of a catalog, relative to its directory and separated by `/`.
 *
 * Every version of a configuration has a directory `<id>/v<version>` with its defaults `<id>.yaml`, its schema
 * `<id>.schema.json` and its documentation `<id>.md`; the directory of the catalog holds `index.json` and
 * `versions.lock`. The functions only join texts; they check nothing.
 *
 * @since 1.0.0
 */
public object CatalogPaths {
    /**
     * The index of the catalog.
     *
     * @since 1.0.0
     */
    public const val INDEX: String = "index.json"

    /**
     * The lock of the frozen versions, a text of ASCII lines separated by `\n` (a `\r` before it is ignored when
     * read):
     *
     * ```
     * # comment lines and blank lines are skipped
     * format 1
     * <id> <version> <sha256>
     * ```
     *
     * The first line that is no comment is `format 1`; every further one names an id of a configuration, a version
     * as a decimal number without leading zeros and the SHA-256 of its schema as 64 lower-case hexadecimal digits,
     * separated by single spaces, sorted by id and then version, each version of an id once. The hash covers the
     * normalized schema: the canonical JSON (keys sorted, pretty printed as in `<id>.schema.json`) of the schema
     * without the annotations `description`, `title`, `examples`, `${'$'}comment` and `deprecated`, removed from every
     * schema object, the definitions of `${'$'}defs` and every nested schema included, but never from values such as
     * `default`, `const` or `enum` or from the names of properties. Everything that affects validation or stored
     * values, `default` included, is frozen; a changed description of a released version is not.
     *
     * @since 1.0.0
     */
    public const val LOCK: String = "versions.lock"

    /**
     * Returns the directory of [version] of the configuration [id], such as `server/v2`.
     *
     * @param id the id of the configuration.
     * @param version the version.
     * @return the path.
     * @since 1.0.0
     */
    public fun directoryOf(id: String, version: Int): String = "$id/v$version"

    /**
     * Returns the defaults of [version] of the configuration [id], such as `server/v2/server.yaml`.
     *
     * @param id the id of the configuration.
     * @param version the version.
     * @return the path.
     * @since 1.0.0
     */
    public fun defaultsOf(id: String, version: Int): String = "${directoryOf(id, version)}/$id.yaml"

    /**
     * Returns the schema of [version] of the configuration [id], such as `server/v2/server.schema.json`.
     *
     * @param id the id of the configuration.
     * @param version the version.
     * @return the path.
     * @since 1.0.0
     */
    public fun schemaOf(id: String, version: Int): String = "${directoryOf(id, version)}/$id.schema.json"

    /**
     * Returns the documentation of [version] of the configuration [id], such as `server/v2/server.md`.
     *
     * @param id the id of the configuration.
     * @param version the version.
     * @return the path.
     * @since 1.0.0
     */
    public fun documentationOf(id: String, version: Int): String = "${directoryOf(id, version)}/$id.md"
}
