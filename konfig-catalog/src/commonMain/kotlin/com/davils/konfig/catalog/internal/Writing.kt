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

import com.davils.konfig.catalog.CatalogFile
import com.davils.konfig.catalog.CatalogTarget
import com.davils.konfig.catalog.CatalogWriting
import com.davils.kore.core.failure.attempted

internal object Writing {
    suspend fun write(files: List<CatalogFile>, target: CatalogTarget): CatalogWriting {
        val written = mutableListOf<String>()
        files.forEach { file ->
            val failure = attempted { target.write(path = file.path, text = file.text) }.exceptionOrNull()
            if (failure != null) return CatalogWriting.Failed(path = file.path, written = written, cause = failure)
            written += file.path
        }
        return CatalogWriting.Written(written)
    }
}
