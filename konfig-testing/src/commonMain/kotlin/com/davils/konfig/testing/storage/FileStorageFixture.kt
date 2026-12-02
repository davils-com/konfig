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

package com.davils.konfig.testing.storage

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.fileSystem
import com.davils.katalog.core.memory.MemoryProvider
import com.davils.katalog.core.memory.memory
import com.davils.katalog.core.memory.memoryProvider
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.Scheme
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.fileStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

/**
 * The fixture of a fresh [fileStorage] per check over a file system of Katalog with a fresh provider in memory mounted
 * at [SCHEME], the configuration below [ROOT] and the state below [STATE]; it runs the contract against the storage
 * of files, through the paths, locks, atomic writes and watches of the virtual file system.
 *
 * The file system runs in a child of the scope of the caller and is closed after every test.
 *
 * @since 1.0.0
 */
public object FileStorageFixture : StorageFixture {
    /**
     * The scheme the provider in memory is mounted at, `memory`.
     *
     * @since 1.0.0
     */
    public val SCHEME: Scheme = Scheme.of("memory")

    /**
     * The root of the configuration, `memory://config`.
     *
     * @since 1.0.0
     */
    public val ROOT: Path = Path.parse("memory://config")

    /**
     * The root of the state, `memory://state`.
     *
     * @since 1.0.0
     */
    public val STATE: Path = Path.parse("memory://state")

    /**
     * Passes a new storage of files in memory to [test] and closes its file system afterwards.
     *
     * @param test the test.
     * @since 1.0.0
     */
    override suspend fun use(test: suspend (ConfigStorage) -> Unit) {
        withFiles(memoryProvider()) { files -> test(fileStorage(files, root = ROOT, state = STATE)) }
    }

    /**
     * Passes two storages of files over two file systems that mount the same provider in memory to [test], as two
     * processes on one disk, and closes both file systems afterwards.
     *
     * @param test the test, given the watching and the writing storage.
     * @return `true`.
     * @since 1.0.0
     */
    override suspend fun useShared(test: suspend (ConfigStorage, ConfigStorage) -> Unit): Boolean {
        val provider = memoryProvider()
        withFiles(provider) { first ->
            withFiles(provider) { second ->
                test(fileStorage(first, root = ROOT, state = STATE), fileStorage(second, root = ROOT, state = STATE))
            }
        }
        return true
    }

    private suspend fun withFiles(provider: MemoryProvider, test: suspend (FileSystem) -> Unit) {
        val scope = CoroutineScope(currentCoroutineContext() + Job())
        val files = fileSystem(scope) {
            mount(SCHEME) { memory(provider) }
        }
        try {
            test(files)
        } finally {
            withContext(NonCancellable) { files.close() }
            scope.cancel()
        }
    }

    /**
     * Returns the name of the fixture.
     *
     * @return the fixture.
     * @since 1.0.0
     */
    override fun toString(): String = "FileStorageFixture"
}
