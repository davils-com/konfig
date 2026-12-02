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

import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.ResourceLocking
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.store.storage.memoryStorage
import com.davils.konfig.testing.TestingLimits
import com.davils.konfig.testing.TestingViolationCodes
import com.davils.konfig.testing.fixture.BlindStorage
import com.davils.kore.core.validation.report.ValidationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.flow.emptyFlow
import kotlin.time.Duration.Companion.seconds

private const val TEXT: String = "port: 1\n"
private const val MAX_SIZE: Long = 1_024L
private const val THIRD: Int = 3

private val SERVER: Resource = Resource(ResourceArea.Config, "server.yaml")

private fun codesOf(exception: ValidationException) = exception.report.violations.map { violation -> violation.code }

class FaultyStorageTest : FunSpec({
    coroutineTestScope = true

    context("a faulty storage without faults") {
        test("passes every call and counts it") {
            val faulty = faultyStorage(memoryStorage())
            faulty.write(resource = SERVER, text = TEXT, ifUnchanged = null, isPrivate = false) shouldBe
                ResourceWrite.Written
            faulty.read(SERVER, MAX_SIZE).shouldBeInstanceOf<ResourceRead.Present>()
            faulty.list(ResourceArea.Config, "") shouldBe ResourceListing.Listed(listOf("server.yaml"))
            val locking = faulty.lock(SERVER, 1.seconds)
            val locked = locking.shouldBeInstanceOf<ResourceLocking.Locked>()
            locked.lock.release()
            faulty.delete(SERVER, null) shouldBe ResourceWrite.Written
            StorageOperation.entries.forEach { operation -> faulty.callsOf(operation) shouldBe 1 }
            faulty.mutations shouldBe 2
            faulty.isCrashed shouldBe false
            faulty.kind shouldBe "memory"
            faulty.isReadOnly shouldBe false
            faulty.crashAfter shouldBe null
            faulty.faults shouldBe emptyList()
            faulty.toString() shouldContain "mutations=2"
            faultyStorage(BlindStorage()).watch() shouldBe emptyFlow()
        }
    }

    context("a faulty storage with faults") {
        test("fails the declared calls of every operation") {
            val faulty = faultyStorage(memoryStorage()) {
                fail(StorageOperation.Read)
                fail(operation = StorageOperation.Write, at = 2, times = 2, failure = StorageFailure.QuotaExceeded)
                fail(StorageOperation.Delete, failure = StorageFailure.AccessDenied)
                fail(StorageOperation.List)
                fail(StorageOperation.Lock, failure = StorageFailure.Locked)
            }
            faulty.read(SERVER, MAX_SIZE) shouldBe ResourceRead.Failed(StorageFailure.Unavailable)
            faulty.read(SERVER, MAX_SIZE) shouldBe ResourceRead.Absent
            val failed = ResourceWrite.Failed(StorageFailure.QuotaExceeded)
            val written = (0..THIRD).map {
                faulty.write(resource = SERVER, text = TEXT, ifUnchanged = null, isPrivate = false)
            }
            written shouldBe listOf(ResourceWrite.Written, failed, failed, ResourceWrite.Written)
            faulty.delete(SERVER, null) shouldBe ResourceWrite.Failed(StorageFailure.AccessDenied)
            faulty.list(ResourceArea.Config, "") shouldBe ResourceListing.Failed(StorageFailure.Unavailable)
            faulty.lock(SERVER, 1.seconds) shouldBe ResourceLocking.Failed(StorageFailure.Locked)
            faulty.faults.first() shouldBe faulty.faults.first()
            faulty.faults[1].toString() shouldBe "StorageFault(Write, at=2, times=2, QuotaExceeded)"
            faulty.faults[1].hashCode() shouldBe faulty.faults[1].hashCode()
            faulty.faults[1].equals(faulty) shouldBe false
            faulty.mutations shouldBe THIRD + 2
        }

        test("crashes after the declared mutations and on every mutation after them") {
            val storage = memoryStorage()
            val faulty = faultyStorage(storage) { crashAfter = 1 }
            faulty.write(resource = SERVER, text = TEXT, ifUnchanged = null, isPrivate = false) shouldBe
                ResourceWrite.Written
            shouldThrow<StorageCrash> { faulty.delete(SERVER, null) }
            shouldThrow<StorageCrash> {
                faulty.write(resource = SERVER, text = "", ifUnchanged = null, isPrivate = false)
            }.message shouldBe "The process crashed while it changed the storage"
            faulty.isCrashed shouldBe true
            faulty.mutations shouldBe 1
            faulty.callsOf(StorageOperation.Write) shouldBe 2
            faulty.read(SERVER, MAX_SIZE).shouldBeInstanceOf<ResourceRead.Present>().text shouldBe TEXT
            storage.read(SERVER, MAX_SIZE).shouldBeInstanceOf<ResourceRead.Present>()
        }
    }

    context("the faults of a storage") {
        test("refuse counts below 1 and a negative crash") {
            val refusal = shouldThrow<ValidationException> {
                faultyStorage(memoryStorage()) {
                    fail(StorageOperation.Read, at = 0)
                    crashAfter = -1
                }
            }
            codesOf(refusal) shouldBe listOf(TestingViolationCodes.INVALID_FAULT, TestingViolationCodes.INVALID_FAULT)
            shouldThrow<ValidationException> {
                faultyStorage(
                    memoryStorage(),
                ) { fail(StorageOperation.Read, times = 0) }
            }
        }

        test("keep as many faults as allowed and report one more") {
            faultyStorage(memoryStorage()) {
                repeat(TestingLimits.MAX_FAULTS) { fail(StorageOperation.Read) }
            }.faults.size shouldBe TestingLimits.MAX_FAULTS
            val refusal = shouldThrow<ValidationException> {
                faultyStorage(memoryStorage()) { repeat(TestingLimits.MAX_FAULTS + 1) { fail(StorageOperation.Read) } }
            }
            codesOf(refusal) shouldContain TestingViolationCodes.TOO_MANY
        }
    }
})
