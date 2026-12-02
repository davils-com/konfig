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

import com.davils.konfig.store.internal.MemoryStorage

/**
 * Creates a storage in memory, for tests, for servers without a disk and for configurations of defaults only.
 *
 * The storage keeps its texts as long as it lives and shares them with every store it is handed to; its locks hold
 * within the process. It watches its own writes. It is safe to use from several coroutines.
 *
 * @return the storage.
 * @since 1.0.0
 */
public fun memoryStorage(): ConfigStorage = MemoryStorage()
