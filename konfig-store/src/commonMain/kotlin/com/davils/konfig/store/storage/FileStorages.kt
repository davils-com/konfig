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

package com.davils.konfig.store.storage

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.path.Path
import com.davils.konfig.store.internal.FileStorage

/**
 * Creates a storage over a file system of Katalog: the local disk, the origin private file system of the browser, a
 * file system in memory or, read-only, an archive.
 *
 * ```kotlin
 * val storage = fileStorage(fileSystem, root = Path.parse("config://"), state = Path.parse("state://configuration"))
 * ```
 *
 * The texts of the configurations are the files below [root], such as `user/server.yaml`; a name with a scheme,
 * which only an allowed include reaches, is the path of that scheme. Everything the store keeps for itself, its
 * journals, histories and locks, lies below [state], a place the application hands over and the store never
 * chooses: a mount of the state directory of the operating system is the natural choice. Before the
 * store writes its first record there, it creates [state] and gives it the permissions of the owner only where the
 * provider has permissions, so that no other user reaches the texts it keeps; a mount with `isOwnerOnly` protects
 * every file from its creation on.
 *
 * Every write of a file replaces it atomically as far as its provider does, after checking under the lock of the
 * file that it still holds the text the store read. The locks are files below `state/locks`, locked through the
 * file system with the timeout of the store, so that every store using the same state coordinates its writes; a
 * provider without locks fails every write with [StorageFailure.Unsupported] instead of writing unlocked. The storage
 * is read-only if the mount of [root] or of [state] is. It watches [root] through the file system.
 *
 * @param fileSystem the file system.
 * @param root the directory of the configuration texts.
 * @param state the directory of the state of the store, outside [root] or in a directory below it that no
 * configuration names.
 * @return the storage.
 * @since 1.0.0
 */
public fun fileStorage(fileSystem: FileSystem, root: Path, state: Path): ConfigStorage =
    fileStorage(fileSystem = fileSystem, root = root, state = state, shared = emptyList())

/**
 * Creates a storage over a file system of Katalog like the other `fileStorage`, which also watches the directories
 * [shared], the places outside [root] that a scope or an include names with a scheme, such as `system://server.yaml`
 * below `system://`.
 *
 * A directory that does not exist yet or whose watch ends is tried again every 30 seconds, and whoever watches reads
 * again then, so that a directory an administrator creates later is followed without a restart.
 *
 * @param fileSystem the file system.
 * @param root the directory of the configuration texts.
 * @param state the directory of the state of the store.
 * @param shared the further directories that are watched, each on a mount of its own.
 * @return the storage.
 * @since 2.1.0
 */
public fun fileStorage(fileSystem: FileSystem, root: Path, state: Path, shared: List<Path>): ConfigStorage =
    FileStorage(fileSystem = fileSystem, root = root, state = state, shared = shared.toList())
