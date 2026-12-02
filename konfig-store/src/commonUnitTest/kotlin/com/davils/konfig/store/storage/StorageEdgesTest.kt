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
import com.davils.katalog.core.fileSystem
import com.davils.katalog.core.memory.memory
import com.davils.katalog.core.memory.memoryProvider
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.Scheme
import com.davils.katalog.core.writeText
import com.davils.katalog.web.WebStorageArea
import com.davils.katalog.web.webStorage
import com.davils.konfig.core.secret.SecretResolution
import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.fileSecrets
import com.davils.konfig.store.fixture.FakeKeyValueStore
import com.davils.konfig.store.fixture.MAX_SIZE
import com.davils.konfig.store.fixture.MEMORY
import com.davils.konfig.store.fixture.ROOT
import com.davils.konfig.store.fixture.STATE
import com.davils.konfig.store.fixture.SkewedProvider
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.firstOf
import com.davils.konfig.store.fixture.inRealTime
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.onlyWhen
import com.davils.konfig.store.fixture.released
import com.davils.konfig.store.fixture.state
import com.davils.konfig.store.fixture.withFiles
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val TEXT: String = "port: 1\n"
private const val SERVER_YAML: String = "server.yaml"
private const val EVENTS: Int = 3
private val SKEWED: Scheme = Scheme.of("skewed")

private suspend fun withSkewed(test: suspend (FileSystem, SkewedProvider) -> Unit) {
    val scope = CoroutineScope(currentCoroutineContext() + Job())
    val memory = memoryProvider()
    memory.put(path = "config/$SERVER_YAML", text = TEXT)
    memory.put(path = "secrets/db", text = "hunter2")
    val skewed = SkewedProvider(memory)
    val files = fileSystem(scope) { mount(SKEWED) { provider = skewed } }
    try {
        test(files, skewed)
    } finally {
        withContext(NonCancellable) { files.close() }
        scope.cancel()
    }
}

class StorageEdgesTest : FunSpec({
    coroutineTestScope = true

    context("the storage on a file system") {
        test("fails a read that its provider fails after the size was checked") {
            withSkewed { files, skewed ->
                val storage = fileStorage(
                    files,
                    root = Path.parse("skewed://config"),
                    state = Path.parse("skewed://state"),
                )
                skewed.isFailingReads = true
                storage.read(config(SERVER_YAML), MAX_SIZE) shouldBe ResourceRead.Failed(StorageFailure.Corrupt)
                skewed.isFailingReads = false
                skewed.claimedSize = 1L
                storage.read(config(SERVER_YAML), maxSize = 2L) shouldBe ResourceRead.TooLarge(2L + 1L)
                skewed.claimedSize = StoreLimits.HARD_RESOURCE_SIZE + 1L
                storage.write(
                    resource = config(SERVER_YAML),
                    text = TEXT,
                    ifUnchanged = ResourceStamp.of(TEXT),
                    isPrivate = false,
                ) shouldBe
                    ResourceWrite.Conflict
                storage.isReadOnly shouldBe false
                storage
                    .write(resource = config(SERVER_YAML), text = TEXT, ifUnchanged = null, isPrivate = false)
                    .shouldBeInstanceOf<ResourceWrite.Failed>()
                storage.lock(config(SERVER_YAML), 1.seconds).shouldBeInstanceOf<ResourceLocking.Failed>()
            }
        }

        test("checks the file of a secret before and after reading it") {
            withSkewed { files, skewed ->
                val resolver = fileSecrets(files, Path.parse("skewed://secrets"), maxSize = 4L)
                skewed.claimedSize = 1L
                resolver.resolve("db") shouldBe SecretResolution.Failed
                skewed.claimedSize = null
                skewed.isFailingReads = true
                resolver.resolve("db") shouldBe SecretResolution.Failed
                resolver.resolve("a\u0000b") shouldBe SecretResolution.Missing
            }
        }

        test("is not read-only when its root is mounted nowhere and fails what it cannot reach") {
            withFiles { files ->
                val storage = fileStorage(files, root = Path.parse("none://config"), state = STATE)
                storage.isReadOnly shouldBe false
                storage.delete(config(SERVER_YAML), ifUnchanged = ResourceStamp.ABSENT) shouldBe
                    ResourceWrite.Failed(StorageFailure.Unavailable)
                storage.list(ResourceArea.Config, "") shouldBe ResourceListing.Failed(StorageFailure.Unavailable)
                withTimeout(1.minutes) { storage.watch().toList() } shouldBe emptyList()
            }
        }

        test("writes a private configuration text without changing its directory") {
            withFiles { files ->
                val storage = fileStorage(files, root = ROOT, state = STATE)
                storage.write(
                    resource = config(SERVER_YAML),
                    text = TEXT,
                    ifUnchanged = null,
                    isPrivate = true,
                ) shouldBe ResourceWrite.Written
                storage.list(
                    ResourceArea.Config,
                    SERVER_YAML,
                ) shouldBe ResourceListing.Failed(StorageFailure.Unsupported)
            }
        }

        test("lists as many files as allowed and refuses more") {
            val provider = memoryProvider()
            repeat(
                StoreLimits.MAX_LISTED_RESOURCES,
            ) { index -> provider.put(path = "config/many/r$index", text = TEXT) }
            withFiles(provider) { files ->
                val storage = fileStorage(files, root = ROOT, state = STATE)
                storage.list(ResourceArea.Config, "many").shouldBeInstanceOf<ResourceListing.Listed>()
                files.writeText(Path.parse("memory://config/many/last"), TEXT)
                storage.list(ResourceArea.Config, "many") shouldBe ResourceListing.Failed(StorageFailure.TooMany)
            }
        }

        test("reports moved texts, resynchronisations and nothing outside its root") {
            val provider = memoryProvider()
            val scope = CoroutineScope(currentCoroutineContext() + Job())
            val files = fileSystem(scope) {
                mount(MEMORY) {
                    memory(provider)
                    isWatched = true
                }
            }
            val storage = fileStorage(files, root = ROOT, state = STATE)
            files.writeText(Path.parse("memory://config/a.yaml"), TEXT)
            val changes = withTimeout(1.minutes) {
                coroutineScope {
                    val collected = async { storage.watch().firstOf(EVENTS) }
                    delay(1.seconds)
                    files.writeText(Path.parse("memory://state/x"), TEXT)
                    files.move(
                        source = Path.parse("memory://config/a.yaml"),
                        target = Path.parse("memory://config/b.yaml"),
                    )
                    delay(1.seconds)
                    provider.resync()
                    collected.await()
                }
            }
            changes shouldContain ResourceChange.Changed(config("b.yaml"))
            files.close()
            scope.cancel()
        }
    }

    context("the storage of keys and values") {
        test("lists only resources below its root, as many as allowed") {
            val values = FakeKeyValueStore()
            val storage = keyValueStorage(values)
            storage.write(resource = config("system://a.yaml"), text = TEXT, ifUnchanged = null, isPrivate = false)
            storage.list(ResourceArea.Config, "") shouldBe ResourceListing.Listed(emptyList())
            repeat(StoreLimits.MAX_LISTED_RESOURCES) { index -> values.values["config:c:r$index:h"] = "g;0;s;m" }
            storage.list(ResourceArea.Config, "").shouldBeInstanceOf<ResourceListing.Listed>()
            values.values["config:c:last:h"] = "g;0;s;m"
            storage.list(ResourceArea.Config, "") shouldBe ResourceListing.Failed(StorageFailure.TooMany)
        }

        test("reads again when a key vanishes and fails when one cannot be read") {
            val values = FakeKeyValueStore()
            val storage = keyValueStorage(values)
            storage.write(
                resource = config(SERVER_YAML),
                text = linesOf("a: 1", "b: 2"),
                ifUnchanged = null,
                isPrivate = false,
            )
            val key = values.values.keys.first { candidate -> candidate.endsWith(":a") }
            values.getOverride = { candidate -> KeyValueRead.Absent.takeIf { candidate == key } }
            storage.read(config(SERVER_YAML), MAX_SIZE) shouldBe ResourceRead.Failed(StorageFailure.Unavailable)
            values.getOverride = { candidate -> KeyValueRead.Failed(StorageFailure.Failed).takeIf { candidate == key } }
            storage.read(config(SERVER_YAML), MAX_SIZE) shouldBe ResourceRead.Failed(StorageFailure.Failed)
            values.getOverride = { null }
            val index = values.values.keys.first { candidate -> ":i:" in candidate }
            values.getOverride = { candidate ->
                onlyWhen(isAffected = candidate == index, result = KeyValueRead.Failed(StorageFailure.Failed))
            }
            storage.read(config(SERVER_YAML), MAX_SIZE) shouldBe ResourceRead.Failed(StorageFailure.Failed)
            values.getOverride = { candidate -> KeyValueRead.Absent.takeIf { candidate == index } }
            storage.read(config(SERVER_YAML), MAX_SIZE) shouldBe ResourceRead.Failed(StorageFailure.Unavailable)
            values.getOverride = { null }
            values.values[index] = "a"
            storage.read(config(SERVER_YAML), MAX_SIZE) shouldBe ResourceRead.Failed(StorageFailure.Corrupt)
        }

        test("writes even when it cannot list the keys to sweep and keeps keys of an unknown age") {
            val values = FakeKeyValueStore()
            val storage = keyValueStorage(values) { grace = 0.seconds }
            values.values["config:c:server.yaml:g:x.y:a"] = "1"
            storage.write(
                resource = config(SERVER_YAML),
                text = TEXT,
                ifUnchanged = null,
                isPrivate = false,
            ) shouldBe ResourceWrite.Written
            values.values.keys shouldContain "config:c:server.yaml:g:x.y:a"
            values.listFailure = StorageFailure.Failed
            storage.write(
                resource = config(SERVER_YAML),
                text = "port: 2\n",
                ifUnchanged = null,
                isPrivate = false,
            ) shouldBe
                ResourceWrite.Written
            state("x").area shouldBe ResourceArea.State
        }
    }

    context("the adapter of Web Storage") {
        test("reports a runtime without Web Storage and locks within the process") {
            val values = webStorageValues(webStorage(WebStorageArea.Local) { prefix = "app." })
            values.kind shouldBe "web-storage"
            val storage = keyValueStorage(values)
            storage.write(resource = config(SERVER_YAML), text = TEXT, ifUnchanged = null, isPrivate = false) shouldBe
                ResourceWrite.Failed(StorageFailure.Unavailable)
            storage.read(config(SERVER_YAML), MAX_SIZE) shouldBe ResourceRead.Failed(StorageFailure.Unavailable)
            storage.list(ResourceArea.Config, "") shouldBe ResourceListing.Failed(StorageFailure.Unavailable)
            inRealTime {
                val held = storage.lock(config(SERVER_YAML), 1.seconds).shouldBeInstanceOf<ResourceLocking.Locked>()
                storage.lock(config(SERVER_YAML), Duration.ZERO) shouldBe ResourceLocking.Failed(StorageFailure.Locked)
                held.lock.release()
                held.lock.release()
                released(storage.lock(config(SERVER_YAML), 1.seconds))
            }
            withTimeout(1.minutes) { storage.watch().toList() } shouldBe emptyList()
        }
    }

    context("the locks within a process") {
        test("are granted once the holder releases them within the timeout") {
            val storage = memoryStorage()
            val held = storage.lock(config(SERVER_YAML), 1.seconds).shouldBeInstanceOf<ResourceLocking.Locked>()
            coroutineScope {
                val waiting = async { storage.lock(config(SERVER_YAML), 2.seconds) }
                launch { held.lock.release() }
                released(waiting.await())
            }
        }
    }
})
