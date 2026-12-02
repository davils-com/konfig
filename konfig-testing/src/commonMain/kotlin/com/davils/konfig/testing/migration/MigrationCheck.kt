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

package com.davils.konfig.testing.migration

/**
 * What a check of a migration contract verifies, and so what a [MigrationFailure] broke.
 *
 * @since 1.0.0
 */
public enum class MigrationCheck {
    /**
     * The migrations lead from the oldest version to the current one, one step at a time.
     *
     * @since 1.0.0
     */
    Chain,

    /**
     * Every version from the oldest to the current one has a sample, and every sample has a version the definition
     * knows.
     *
     * @since 1.0.0
     */
    Coverage,

    /**
     * The text of a sample is one valid document of its version, without includes.
     *
     * @since 1.0.0
     */
    Parsing,

    /**
     * A sample migrates up to the current version.
     *
     * @since 1.0.0
     */
    Upgrade,

    /**
     * The upgraded sample resolves and decodes as the current model, its schema and its validation included.
     *
     * @since 1.0.0
     */
    Decoding,

    /**
     * Migrating a sample again yields the same tree, and the upgraded tree written as a text of the current version
     * and read back is the same tree and is not migrated again.
     *
     * @since 1.0.0
     */
    Idempotence,

    /**
     * Migrating a sample up to every version in between and from there to the current one yields the same tree as
     * migrating it at once.
     *
     * @since 1.0.0
     */
    Composition,

    /**
     * Migrating the upgraded sample down to every version the chain reaches downwards and up again yields the same
     * tree.
     *
     * @since 1.0.0
     */
    RoundTrip,

    /**
     * A key the model does not know survives the upgrade and every round trip, and the upgraded tree with it
     * resolves, for a definition that keeps or warns about unknown keys.
     *
     * @since 1.0.0
     */
    UnknownKeys,
}
