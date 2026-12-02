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

package com.davils.konfig.store

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.path.Path
import com.davils.konfig.core.secret.SecretResolver
import com.davils.konfig.store.internal.FileSecretResolver

/**
 * The scheme of the secret references [fileSecrets] resolves, as in `${file:database/password}`.
 *
 * @since 1.0.0
 */
public const val FILE_SCHEME: String = "file"

/**
 * Creates the resolver of `${file:<path>}` references: the secret is the content of the file `<path>` below [root]
 * of [fileSystem], as UTF-8, without one line break at its end, such as the files of Docker and Kubernetes secrets.
 *
 * The path is relative to [root] and never climbs above it; a path that would is reported as missing. The size of
 * the file is checked before it is read, and a file larger than [maxSize] is never read but reported as failed, as is
 * a file that grows past it while it is read. The resolver reads through the file system and shows no part of a file
 * anywhere.
 *
 * @param fileSystem the file system.
 * @param root the directory of the secret files.
 * @param maxSize the largest file in bytes, from 1 to [StoreLimits.HARD_SECRET_SIZE]; [StoreLimits.MAX_SECRET_SIZE]
 * by default.
 * @return the resolver.
 * @throws IllegalArgumentException if [maxSize] is out of its range.
 * @since 1.0.0
 */
public fun fileSecrets(
    fileSystem: FileSystem,
    root: Path,
    maxSize: Long = StoreLimits.MAX_SECRET_SIZE,
): SecretResolver {
    require(maxSize in 1L..StoreLimits.HARD_SECRET_SIZE) {
        "The largest secret file must lie between 1 and ${StoreLimits.HARD_SECRET_SIZE} bytes"
    }
    return FileSecretResolver(fileSystem = fileSystem, root = root, maxSize = maxSize)
}
