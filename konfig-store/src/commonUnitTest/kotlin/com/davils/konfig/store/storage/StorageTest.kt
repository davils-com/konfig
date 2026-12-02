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

import com.davils.katalog.core.file.FilePermissions
import com.davils.katalog.core.file.FileResult
import com.davils.katalog.core.memory.memoryProvider
import com.davils.katalog.core.path.Path
import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.fixture.MAX_SIZE
import com.davils.konfig.store.fixture.MEMORY
import com.davils.konfig.store.fixture.ROOT
import com.davils.konfig.store.fixture.STATE
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.firstOf
import com.davils.konfig.store.fixture.released
import com.davils.konfig.store.fixture.state
import com.davils.konfig.store.fixture.withFiles
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.yield
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val NONE_YAML: String = "none://x.yaml"

private const val TEXT: String = "port: 1\n"
private const val OTHER: String = "port: 2\n"
private const val SERVER_YAML: String = "server.yaml"

private suspend fun contract(storage: ConfigStorage) {
    val server = config(SERVER_YAML)
    storage.read(server, MAX_SIZE) shouldBe ResourceRead.Absent
    storage.write(
        resource = server,
        text = TEXT,
        ifUnchanged = ResourceStamp.ABSENT,
        isPrivate = false,
    ) shouldBe ResourceWrite.Written
    storage.read(server, MAX_SIZE) shouldBe ResourceRead.Present(TEXT, ResourceStamp.of(TEXT))
    storage.read(server, maxSize = TEXT.length.toLong()).shouldBeInstanceOf<ResourceRead.Present>()
    storage.read(server, maxSize = TEXT.length - 1L) shouldBe ResourceRead.TooLarge(TEXT.length.toLong())
    storage.write(
        resource = server,
        text = OTHER,
        ifUnchanged = ResourceStamp.ABSENT,
        isPrivate = false,
    ) shouldBe ResourceWrite.Conflict
    storage.write(resource = server, text = OTHER, ifUnchanged = ResourceStamp.of(OTHER), isPrivate = false) shouldBe
        ResourceWrite.Conflict
    storage.write(
        resource = server,
        text = OTHER,
        ifUnchanged = ResourceStamp.of(TEXT),
        isPrivate = false,
    ) shouldBe ResourceWrite.Written
    storage.write(resource = config("hosts/alpha.yaml"), text = TEXT, ifUnchanged = null, isPrivate = false) shouldBe
        ResourceWrite.Written
    storage.write(
        resource = state("server/journal"),
        text = TEXT,
        ifUnchanged = null,
        isPrivate = true,
    ) shouldBe ResourceWrite.Written
    storage.list(ResourceArea.Config, "") shouldBe ResourceListing.Listed(listOf(SERVER_YAML))
    storage.list(ResourceArea.Config, "hosts") shouldBe ResourceListing.Listed(listOf("alpha.yaml"))
    storage.list(ResourceArea.Config, "missing") shouldBe ResourceListing.Listed(emptyList())
    storage.list(ResourceArea.State, "server") shouldBe ResourceListing.Listed(listOf("journal"))
    storage.delete(server, ifUnchanged = ResourceStamp.of(TEXT)) shouldBe ResourceWrite.Conflict
    storage.delete(server, ifUnchanged = ResourceStamp.of(OTHER)) shouldBe ResourceWrite.Written
    storage.delete(server, ifUnchanged = null) shouldBe ResourceWrite.Written
    val held = storage.lock(server, 1.seconds).shouldBeInstanceOf<ResourceLocking.Locked>()
    storage.lock(server, Duration.ZERO) shouldBe ResourceLocking.Failed(StorageFailure.Locked)
    storage.lock(server, 1.seconds) shouldBe ResourceLocking.Failed(StorageFailure.Locked)
    held.lock.release()
    held.lock.release()
    released(storage.lock(server, Duration.ZERO))
    storage.isReadOnly shouldBe false
}

private suspend fun watched(storage: ConfigStorage) {
    val changes = coroutineScope {
        val collected = async { storage.watch().firstOf(1) }
        yield()
        storage.write(resource = config(SERVER_YAML), text = TEXT, ifUnchanged = null, isPrivate = false)
        collected.await()
    }
    changes.first() shouldBe ResourceChange.Changed(config(SERVER_YAML))
}

class StorageTest : FunSpec({
    coroutineTestScope = true

    context("the storage in memory") {
        test("keeps the promises of a storage") {
            val storage = memoryStorage()
            contract(storage)
            storage.kind shouldBe "memory"
            storage.toString() shouldContain "Memory"
        }

        test("reports its own writes") {
            watched(memoryStorage())
        }

        test("lists as many resources as allowed and refuses one more") {
            val storage = memoryStorage()
            repeat(StoreLimits.MAX_LISTED_RESOURCES) { index ->
                storage.write(resource = config("many/r$index"), text = TEXT, ifUnchanged = null, isPrivate = false)
            }
            storage.list(ResourceArea.Config, "many").shouldBeInstanceOf<ResourceListing.Listed>()
            storage.write(resource = config("many/last"), text = TEXT, ifUnchanged = null, isPrivate = false)
            storage.list(ResourceArea.Config, "many") shouldBe ResourceListing.Failed(StorageFailure.TooMany)
        }
    }

    context("the storage on a file system") {
        test("keeps the promises of a storage") {
            withFiles { files ->
                val storage = fileStorage(files, root = ROOT, state = STATE)
                contract(storage)
                storage.kind shouldBe "files"
                storage.toString() shouldContain "memory://config"
            }
        }

        test("reports the changes below its root") {
            withFiles { files -> watched(fileStorage(files, root = ROOT, state = STATE)) }
        }

        test("protects its state before it writes the first record there") {
            val provider = memoryProvider()
            withFiles(provider) { files ->
                val storage = fileStorage(files, root = ROOT, state = STATE)
                storage.write(resource = state("server/journal"), text = TEXT, ifUnchanged = null, isPrivate = true)
                files.permissions(STATE).getOrThrowValue() shouldBe FilePermissions.OWNER_ONLY_DIRECTORY
            }
        }

        test("refuses a directory, a resource outside its mounts and an invalid directory") {
            val provider = memoryProvider()
            provider.directory("config/folder.yaml")
            withFiles(provider) { files ->
                val storage = fileStorage(files, root = ROOT, state = STATE)
                storage.read(config("folder.yaml"), MAX_SIZE) shouldBe ResourceRead.Failed(StorageFailure.Unsupported)
                storage.read(config(NONE_YAML), MAX_SIZE) shouldBe ResourceRead.Failed(StorageFailure.Unavailable)
                storage.write(
                    resource = config(NONE_YAML),
                    text = TEXT,
                    ifUnchanged = ResourceStamp.ABSENT,
                    isPrivate = false,
                ) shouldBe
                    ResourceWrite.Failed(StorageFailure.Unavailable)
                storage.delete(config(NONE_YAML), ifUnchanged = null) shouldBe
                    ResourceWrite.Failed(StorageFailure.Unavailable)
                storage.list(
                    ResourceArea.Config,
                    "../outside",
                ) shouldBe ResourceListing.Failed(StorageFailure.AccessDenied)
                released(storage.lock(config(NONE_YAML), 1.seconds))
            }
        }

        test("is read-only on a read-only mount and fails what it cannot do") {
            val provider = memoryProvider()
            provider.put(path = "config/$SERVER_YAML", text = TEXT)
            withFiles(provider, isReadOnly = true) { files ->
                val storage = fileStorage(files, root = ROOT, state = STATE)
                storage.isReadOnly shouldBe true
                storage.read(config(SERVER_YAML), MAX_SIZE).shouldBeInstanceOf<ResourceRead.Present>()
                storage
                    .write(resource = config(SERVER_YAML), text = OTHER, ifUnchanged = null, isPrivate = false)
                    .shouldBeInstanceOf<ResourceWrite.Failed>()
                storage.delete(config(SERVER_YAML), ifUnchanged = null).shouldBeInstanceOf<ResourceWrite.Failed>()
                storage.list(ResourceArea.Config, "").shouldBeInstanceOf<ResourceListing.Listed>()
                storage.lock(config(SERVER_YAML), 1.seconds).shouldBeInstanceOf<ResourceLocking.Failed>()
            }
        }

        test("reads no file larger than the largest it reads") {
            val provider = memoryProvider()
            provider.put(path = "config/$SERVER_YAML", text = TEXT)
            withFiles(provider) { files ->
                val storage = fileStorage(files, root = ROOT, state = STATE)
                storage.read(config(SERVER_YAML), maxSize = 1L) shouldBe ResourceRead.TooLarge(TEXT.length.toLong())
                val path = Path.parse("memory://config/$SERVER_YAML")
                files.stat(path).getOrThrowValue().size shouldBe TEXT.length.toLong()
                MEMORY.value shouldBe "memory"
            }
        }
    }
})

private fun <T> FileResult<T>.getOrThrowValue(): T = (this as FileResult.Success<T>).value
