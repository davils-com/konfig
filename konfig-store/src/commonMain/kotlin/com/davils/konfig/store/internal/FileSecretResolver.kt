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

package com.davils.konfig.store.internal

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.file.FileFailure
import com.davils.katalog.core.file.FileResult
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.RelativePath
import com.davils.katalog.core.readBytes
import com.davils.konfig.core.secret.Secret
import com.davils.konfig.core.secret.SecretResolution
import com.davils.konfig.core.secret.SecretResolver
import com.davils.konfig.store.FILE_SCHEME
import kotlinx.io.bytestring.ByteString

private const val LINE_FEED: String = "\n"
private const val CARRIAGE_RETURN: String = "\r"

internal class FileSecretResolver(
    private val fileSystem: FileSystem,
    private val root: Path,
    private val maxSize: Long,
) : SecretResolver {
    override val scheme: String = FILE_SCHEME

    override suspend fun resolve(locator: String): SecretResolution {
        val relative = RelativePath.parseOrNull(locator)?.takeIf { found -> !found.isEmpty }
        val path = relative?.let(root::resolve) ?: return SecretResolution.Missing
        return when (val found = fileSystem.stat(path)) {
            is FileResult.Success -> sized(path, found.value.size, found.value.isFile)
            is FileResult.Failure -> missingOrFailed(found.failure)
        }
    }

    override fun toString(): String = "FileSecretResolver(maxSize=$maxSize)"

    private suspend fun sized(path: Path, size: Long, isFile: Boolean): SecretResolution {
        if (!isFile || size > maxSize) return SecretResolution.Failed
        return when (val read = fileSystem.readBytes(path = path, length = maxSize + 1L)) {
            is FileResult.Success -> resolutionOf(read.value)
            is FileResult.Failure -> missingOrFailed(read.failure)
        }
    }

    private fun resolutionOf(bytes: ByteString): SecretResolution {
        if (bytes.size > maxSize) return SecretResolution.Failed
        val text = bytes.toByteArray().decodeToString()
        return SecretResolution.Resolved(Secret(trimmed(text)))
    }

    private fun trimmed(text: String): String = text.removeSuffix(LINE_FEED).removeSuffix(CARRIAGE_RETURN)

    private fun missingOrFailed(failure: FileFailure): SecretResolution =
        SecretResolution.Missing.takeIf { failure == FileFailure.NotFound } ?: SecretResolution.Failed
}
