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
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.walk
import java.nio.file.Path as JavaPath

private const val APPLICATION: String = "inventory"
private const val PORT: Int = 9090

private suspend fun withDiskStore(root: JavaPath, test: suspend (ConfigStore) -> Unit) {
    val scope = CoroutineScope(Job())
    val store = configStore(scope) {
        onDisk(application = APPLICATION) { portableRoot = HostPath.parse(root.toString()) }
    }
    try {
        test(store)
    } finally {
        withContext(NonCancellable) { store.close() }
        scope.cancel()
    }
}

@OptIn(ExperimentalPathApi::class)
private suspend fun withTemporaryRoot(test: suspend (JavaPath) -> Unit) {
    val root = createTempDirectory("konfig-disk")
    try {
        test(root)
    } finally {
        root.deleteRecursively()
    }
}

@OptIn(ExperimentalPathApi::class)
private fun filesBelow(root: JavaPath): List<JavaPath> {
    val all = root.walk()
    return all.filter { path -> path.isRegularFile() }.toList()
}

class DiskStoresTest : FunSpec({
    context("a store on the disk") {
        test("writes its configurations into the directories of the application and reads them back") {
            withTemporaryRoot { root ->
                withDiskStore(root) { store ->
                    store.openOrThrow(SERVER).update { current -> current.copy(port = PORT) }
                }

                val texts = filesBelow(root).filter { path -> path.name == "server.yaml" }
                texts shouldHaveSize 1
                val text = texts.single()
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
                runInterruptible { root.listDirectoryEntries() }.shouldBeEmpty()
            }
        }

        test("refuses an application Katalog cannot name directories after") {
            shouldThrow<ValidationException> {
                configStore(CoroutineScope(Job())) { onDisk(application = "Not An Application") }
            }
        }
    }
})
