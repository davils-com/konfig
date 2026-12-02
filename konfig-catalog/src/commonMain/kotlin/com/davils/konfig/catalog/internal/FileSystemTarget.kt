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
import com.davils.katalog.core.file.getOrThrow
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.writeText
import com.davils.konfig.catalog.CatalogTarget

internal class FileSystemTarget(private val fileSystem: FileSystem, private val directory: Path) : CatalogTarget {
    override suspend fun write(path: String, text: String) {
        fileSystem.writeText(directory.resolve(path), text).getOrThrow()
    }

    override fun toString(): String = "FileSystemTarget"
}
