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

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.file.FileResult
import com.davils.katalog.core.path.Path
import com.davils.konfig.catalog.internal.FileSystemTarget
import com.davils.konfig.catalog.internal.PreviousReading

/**
 * Returns a target that writes the files of a catalog below [directory] of this file system, each with
 * [com.davils.katalog.core.writeText], which creates the directories above it and is as atomic as the
 * provider of the mount. A failure is thrown as a [com.davils.katalog.core.file.FileException].
 *
 * @param directory the directory of the catalog.
 * @return the target.
 * @since 1.0.0
 */
public fun FileSystem.catalogTarget(directory: Path): CatalogTarget = FileSystemTarget(this, directory)

/**
 * Reads what an earlier export of [catalog] left below [directory]: `versions.lock` and, for every entry, the schema
 * of its highest locked version.
 *
 * A missing lock or schema is no failure: it reads as absent. Each file is read with at most one byte more than
 * [CatalogLimits.MAX_LOCK_SIZE] or [CatalogLimits.MAX_SCHEMA_SIZE], so a larger file is refused by the plan without
 * being read whole. A lock that cannot be parsed is handed on as it is, and the plan refuses it.
 *
 * @param catalog the catalog whose schemas are read.
 * @param directory the directory of the catalog.
 * @return what was read, or the first failure of the file system other than a missing file.
 * @since 1.0.0
 */
public suspend fun FileSystem.previousCatalog(catalog: ConfigCatalog, directory: Path): FileResult<CatalogPrevious> =
    PreviousReading(this, directory).read(catalog)
