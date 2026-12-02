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

import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.store.storage.memoryStorage

/**
 * Builds the texts a storage holds at the start of a test.
 *
 * ```
 * val seed = storageSeed {
 *     config("server.yaml", "port: 8080\n")
 *     config("hosts/alpha.yaml", "name: alpha\n")
 * }
 * ```
 *
 * @param block declares the texts.
 * @return the seed.
 * @throws com.davils.kore.core.validation.report.ValidationException if a name is no valid resource, a resource is
 * declared twice or more than [com.davils.konfig.testing.TestingLimits.MAX_SEEDED_RESOURCES] are declared.
 * @since 1.0.0
 */
public fun storageSeed(block: StorageSeedBuilder.() -> Unit): StorageSeed {
    val builder = StorageSeedBuilder()
    builder.block()
    return builder.build()
}

/**
 * Writes every text of [seed] to this storage, replacing what it holds there.
 *
 * @param seed the texts.
 * @throws IllegalStateException if the storage refuses a text; the message names the resource, never its text.
 * @since 1.0.0
 */
public suspend fun ConfigStorage.seed(seed: StorageSeed) {
    seed.entries.forEach { (resource, text) ->
        val written = write(resource = resource, text = text, ifUnchanged = null, isPrivate = false)
        check(written == ResourceWrite.Written) { "The storage refused the seed of $resource with $written" }
    }
}

/**
 * Creates a storage in memory that holds the texts [block] declares.
 *
 * @param block declares the texts.
 * @return the storage, a [memoryStorage].
 * @throws com.davils.kore.core.validation.report.ValidationException if the seed is invalid; see [storageSeed].
 * @since 1.0.0
 */
public suspend fun seededMemoryStorage(block: StorageSeedBuilder.() -> Unit): ConfigStorage {
    val storage = memoryStorage()
    storage.seed(storageSeed(block))
    return storage
}

/**
 * Reads the text of [resource], for assertions of a test.
 *
 * @param resource the resource.
 * @param maxSize the most bytes to read.
 * @return the text, or `null` if the resource does not exist.
 * @throws IllegalStateException if the read fails or the resource is larger than [maxSize].
 * @since 1.0.0
 */
public suspend fun ConfigStorage.textOf(resource: Resource, maxSize: Long = StoreLimits.HARD_RESOURCE_SIZE): String? =
    when (val read = read(resource, maxSize)) {
        is ResourceRead.Present -> read.text
        ResourceRead.Absent -> null
        is ResourceRead.TooLarge -> error("$resource is larger than $maxSize bytes")
        is ResourceRead.Failed -> error("$resource cannot be read: ${read.failure}")
    }
