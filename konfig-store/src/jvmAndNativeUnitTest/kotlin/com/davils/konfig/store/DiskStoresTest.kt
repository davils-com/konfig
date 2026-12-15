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

import com.davils.katalog.directories.HostPath
import com.davils.katalog.files.Disk
import com.davils.katalog.files.DiskDirectory
import com.davils.katalog.files.WalkEntry
import com.davils.katalog.files.list
import com.davils.katalog.files.readText
import com.davils.katalog.files.realPath
import com.davils.katalog.files.walk
import com.davils.katalog.files.withTempDirectory
import com.davils.konfig.store.fixture.SERVER
import com.davils.kore.core.validation.report.ValidationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import kotlin.coroutines.EmptyCoroutineContext

private const val APPLICATION: String = "inventory"
private const val PORT: Int = 9090
private const val SCRATCH_PREFIX: String = "konfig-disk-"
private const val TEXT_NAME: String = "server.yaml"

private val testDisk: Disk = Disk(EmptyCoroutineContext)

private suspend fun withDiskStore(root: DiskDirectory, test: suspend (ConfigStore) -> Unit) {
    val scope = CoroutineScope(Job())
    val rootPath = HostPath.parse(root.path.toString(), root.path.style)
    val store = configStore(scope) {
        onDisk(application = APPLICATION) { portableRoot = rootPath }
    }
    try {
        test(store)
    } finally {
        withContext(NonCancellable) { store.close() }
        scope.cancel()
    }
}

private suspend fun withTemporaryRoot(test: suspend (DiskDirectory) -> Unit) {
    testDisk.withTempDirectory(prefix = SCRATCH_PREFIX) { directory ->
        test(testDisk.directory(directory.realPath()))
    }
}

private suspend fun filesBelow(root: DiskDirectory): List<WalkEntry> {
    val all = root.walk().toList()
    return all.filter { walked -> walked.info.isFile }
}

class DiskStoresTest : FunSpec({
    context("a store on the disk") {
        test("writes its configurations into the directories of the application and reads them back") {
            withTemporaryRoot { root ->
                withDiskStore(root) { store ->
                    store.openOrThrow(SERVER).update { current -> current.copy(port = PORT) }
                }

                val texts = filesBelow(root).filter { walked -> walked.entry.name == TEXT_NAME }
                texts shouldHaveSize 1
                val text = testDisk.file(texts.single().path)
                text.readText() shouldContain "port: $PORT"

                withDiskStore(root) { store ->
                    val server = store.openOrThrow(SERVER)
                    val value = server.value.value
                    value.port shouldBe PORT
                }
            }
        }

        test("touches the disk only once it is used") {
            withTemporaryRoot { root ->
                withDiskStore(root) { store -> store.isClosed shouldBe false }

                filesBelow(root).shouldBeEmpty()
                root.list().shouldBeEmpty()
            }
        }

        test("refuses an application Katalog cannot name directories after") {
            shouldThrow<ValidationException> {
                configStore(CoroutineScope(Job())) { onDisk(application = "Not An Application") }
            }
        }
    }
})
