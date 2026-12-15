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

import com.davils.katalog.core.fileSystem
import com.davils.katalog.directories.DirectoriesBuilder
import com.davils.katalog.directories.directories
import com.davils.katalog.local.storage
import com.davils.konfig.store.internal.DEFAULT_CONFIG_ROOT
import com.davils.konfig.store.internal.DEFAULT_STATE_ROOT
import com.davils.konfig.store.internal.DeferredStorage
import com.davils.konfig.store.internal.OpenedStorage
import com.davils.konfig.store.storage.fileStorage

/**
 * Keeps the configurations on the local disk, in the storage directories of [application] on this operating system:
 * the texts in its configuration directory, such as `~/.config/inventory/server.yaml` on Linux,
 * `~/Library/Application Support/inventory/config/server.yaml` on macOS or `%APPDATA%\inventory\config\server.yaml`
 * on Windows, and the journals, histories and locks of the store in `konfig` of its state directory.
 *
 * The store opens a file system of Katalog over those directories, through katalog-local, on its first access and
 * closes it with [ConfigStore.close]. Its writes are atomic and durable, confined below the directories and guarded by
 * the locks of the operating system. It exists on the JVM and on Kotlin/Native, which have a local disk, and not on
 * WebAssembly, which has none.
 *
 * ```kotlin
 * val store = configStore(scope) { onDisk(application = "inventory") }
 * ```
 *
 * @param application the name of the application, which names its directories.
 * @param block further settings of the directories, such as a portable root or an override of an area.
 * @throws com.davils.kore.core.validation.report.ValidationException if [application] or [block] declares directories
 * Katalog refuses.
 * @since 1.0.0
 */
public fun ConfigStoreBuilder.onDisk(application: String, block: DirectoriesBuilder.() -> Unit = {}) {
    val owner = scope
    val directories = directories {
        this.application = application
        block()
    }
    storage = DeferredStorage(kind = "files") {
        val files = fileSystem(owner) { storage(directories) }
        val opened = fileStorage(fileSystem = files, root = DEFAULT_CONFIG_ROOT, state = DEFAULT_STATE_ROOT)
        OpenedStorage(storage = opened) { files.close() }
    }
}
