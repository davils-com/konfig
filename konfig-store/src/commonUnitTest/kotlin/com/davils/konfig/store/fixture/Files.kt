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

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.fileSystem
import com.davils.katalog.core.memory.MemoryProvider
import com.davils.katalog.core.memory.memory
import com.davils.katalog.core.memory.memoryProvider
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.Scheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

internal val MEMORY: Scheme = Scheme.of("memory")

internal val ROOT: Path = Path.parse("memory://config")

internal val STATE: Path = Path.parse("memory://state")

internal suspend fun withFiles(
    provider: MemoryProvider = memoryProvider(),
    isReadOnly: Boolean = false,
    test: suspend (FileSystem) -> Unit,
) {
    val scope = CoroutineScope(currentCoroutineContext() + Job())
    val files = fileSystem(scope) {
        mount(MEMORY) {
            memory(provider)
            this.isReadOnly = isReadOnly
        }
    }
    try {
        test(files)
    } finally {
        withContext(NonCancellable) { files.close() }
        scope.cancel()
    }
}
