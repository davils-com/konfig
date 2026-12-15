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

package com.davils.konfig.store.fixture

import com.davils.katalog.core.file.FileAttributes
import com.davils.katalog.core.file.FileFailure
import com.davils.katalog.core.memory.MemoryProvider
import com.davils.katalog.core.path.RelativePath
import com.davils.katalog.core.provider.FileProvider
import com.davils.katalog.core.provider.ProviderResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.io.bytestring.ByteString

internal class SkewedProvider(private val provider: MemoryProvider) : FileProvider by provider {
    var isFailingReads: Boolean = false

    var claimedSize: Long? = null

    override suspend fun attributes(path: RelativePath): ProviderResult<FileAttributes> {
        val found = provider.attributes(path)
        val attributes = when (found) {
            is ProviderResult.Success -> found.value
            is ProviderResult.Failure -> null
        }
        val size = claimedSize
        if (attributes == null || size == null) return found
        return ProviderResult.Success(
            FileAttributes(kind = attributes.kind, size = size, modifiedAt = attributes.modifiedAt),
        )
    }

    override fun read(
        path: RelativePath,
        offset: Long,
        length: Long?,
        chunkSize: Int,
    ): Flow<ProviderResult<ByteString>> {
        if (isFailingReads) return flowOf(ProviderResult.Failure(FileFailure.Corrupt("broken")))
        return provider.read(path = path, offset = offset, length = length, chunkSize = chunkSize)
    }
}
