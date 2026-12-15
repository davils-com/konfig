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

package com.davils.konfig.catalog.internal

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.file.FileFailure
import com.davils.katalog.core.file.FileResult
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.readBytes
import com.davils.konfig.catalog.CatalogLimits
import com.davils.konfig.catalog.CatalogPaths
import com.davils.konfig.catalog.CatalogPrevious
import com.davils.konfig.catalog.ConfigCatalog
import kotlinx.io.bytestring.decodeToString

internal class PreviousReading(private val fileSystem: FileSystem, private val directory: Path) {
    suspend fun read(catalog: ConfigCatalog): FileResult<CatalogPrevious> =
        when (val lock = textOf(CatalogPaths.LOCK, CatalogLimits.MAX_LOCK_SIZE)) {
            is FileResult.Failure -> lock
            is FileResult.Success -> withSchemas(catalog, lock.value)
        }

    private suspend fun withSchemas(catalog: ConfigCatalog, lock: String?): FileResult<CatalogPrevious> {
        val reading = LockReading.of(lock)
        val schemas = mutableMapOf<String, String>()
        catalog.entries.forEach { entry ->
            val path = reading.highestOf(entry.id)?.let { highest -> CatalogPaths.schemaOf(entry.id, highest) }
            val read = path?.let { located -> textOf(located, CatalogLimits.MAX_SCHEMA_SIZE) }
            val text = when (read) {
                is FileResult.Success -> read.value
                is FileResult.Failure -> return read
                null -> null
            }
            if (path != null && text != null) schemas[path] = text
        }
        return FileResult.Success(CatalogPrevious(lock = lock, schemas = schemas))
    }

    private suspend fun textOf(path: String, limit: Int): FileResult<String?> {
        val read = fileSystem.readBytes(directory.resolve(path), length = limit + 1L)
        val isAbsent = read is FileResult.Failure && read.failure == FileFailure.NotFound
        if (isAbsent) return FileResult.Success(null)
        return when (read) {
            is FileResult.Failure -> read
            is FileResult.Success -> FileResult.Success(read.value.decodeToString())
        }
    }
}
