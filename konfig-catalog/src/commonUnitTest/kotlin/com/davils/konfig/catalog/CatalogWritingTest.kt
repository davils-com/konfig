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

package com.davils.konfig.catalog

import com.davils.katalog.core.file.FileFailure
import com.davils.katalog.core.file.FileResult
import com.davils.katalog.core.file.getOrThrow
import com.davils.katalog.core.readText
import com.davils.katalog.core.writeText
import com.davils.konfig.catalog.fixture.APPLICATION
import com.davils.konfig.catalog.fixture.CATALOG_DIRECTORY
import com.davils.konfig.catalog.fixture.GATEWAY
import com.davils.konfig.catalog.fixture.GATEWAY_ID
import com.davils.konfig.catalog.fixture.GATEWAY_RAISED
import com.davils.konfig.catalog.fixture.GATEWAY_UNMIGRATED
import com.davils.konfig.catalog.fixture.RecordingTarget
import com.davils.konfig.catalog.fixture.usingFiles
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf

private val gateway: ConfigCatalog = catalog(APPLICATION) { entry(GATEWAY) }
private val raised: ConfigCatalog = catalog(APPLICATION) { entry(GATEWAY_RAISED) }

class CatalogWritingTest : FunSpec({
    coroutineTestScope = true

    context("writing a plan") {
        test("hands every file to the target in its order, the lock last") {
            val plan = gateway.plan()
            val target = RecordingTarget()
            val written = plan.write(target).shouldBeInstanceOf<CatalogWriting.Written>()
            written.paths shouldContainExactly plan.export.paths
            target.written.keys.toList() shouldContainExactly plan.export.paths
            target.written.keys.last() shouldBe CatalogPaths.LOCK
            written shouldBe CatalogWriting.Written(plan.export.paths)
            written.hashCode() shouldBe plan.export.paths.hashCode()
            written.toString() shouldBe "Written(files=5)"
            written shouldNotBe CatalogWriting.Refused
        }

        test("stops at a failing target and leaves the lock unwritten") {
            val plan = gateway.plan()
            val failing = CatalogPaths.schemaOf(GATEWAY_ID, 1)
            val target = RecordingTarget(failingAt = failing)
            val failed = plan.write(target).shouldBeInstanceOf<CatalogWriting.Failed>()
            failed.path shouldBe failing
            failed.written shouldContainExactly listOf(CatalogPaths.defaultsOf(GATEWAY_ID, 1))
            failed.cause.shouldBeInstanceOf<IllegalStateException>()
            failed.toString() shouldBe
                "Failed(\"gateway/v1/gateway.schema.json\", written=1, IllegalStateException)"
            target.written.keys shouldContainExactly setOf(CatalogPaths.defaultsOf(GATEWAY_ID, 1))
        }

        test("names no type for a cause without a name") {
            val anonymous = object : CatalogTarget {
                override suspend fun write(path: String, text: String): Unit = throw object : IllegalStateException() {}
            }
            val failed = gateway.plan().write(anonymous)
            failed.toString() shouldBe """Failed("gateway/v1/gateway.yaml", written=0, )"""
        }
    }

    context("a directory of a file system") {
        test("takes an export and gives it back as the previous one") {
            usingFiles { files ->
                val empty = files.previousCatalog(gateway, CATALOG_DIRECTORY).getOrThrow()
                empty shouldBe CatalogPrevious.NONE
                val target = files.catalogTarget(CATALOG_DIRECTORY)
                target.toString() shouldBe "FileSystemTarget"
                val firstPlan = gateway.plan(empty)
                firstPlan.write(target).shouldBeInstanceOf<CatalogWriting.Written>()
                val lock = files.readText(CATALOG_DIRECTORY.resolve(CatalogPaths.LOCK)).getOrThrow()
                lock shouldStartWith "# The frozen versions"
                val previous = files.previousCatalog(raised, CATALOG_DIRECTORY).getOrThrow()
                previous.lock shouldBe lock
                previous.schemas.keys shouldContainExactly setOf(CatalogPaths.schemaOf(GATEWAY_ID, 1))
                previous.toString() shouldBe "CatalogPrevious(hasLock=true, schemas=1)"
                val plan = raised.plan(previous)
                plan.isAccepted shouldBe true
                plan.write(target).shouldBeInstanceOf<CatalogWriting.Written>()
                val again = files.previousCatalog(raised, CATALOG_DIRECTORY).getOrThrow()
                again.schemas.keys shouldContainExactly setOf(CatalogPaths.schemaOf(GATEWAY_ID, 2))
            }
        }

        test("reads a lock without its schemas") {
            usingFiles { files ->
                val lock = gateway.plan().export[CatalogPaths.LOCK].orEmpty()
                files.writeText(CATALOG_DIRECTORY.resolve(CatalogPaths.LOCK), lock).getOrThrow()
                val previous = files.previousCatalog(raised, CATALOG_DIRECTORY).getOrThrow()
                previous.schemas.keys.shouldBeEmpty()
                val unlocked = catalog(APPLICATION) { entry(GATEWAY_UNMIGRATED) }
                files.previousCatalog(unlocked, CATALOG_DIRECTORY).getOrThrow().lock shouldBe lock
            }
        }

        test("reports a lock or a schema it cannot read") {
            usingFiles { files ->
                files.createDirectory(CATALOG_DIRECTORY.resolve(CatalogPaths.LOCK)).getOrThrow()
                val lockFailure = files.previousCatalog(gateway, CATALOG_DIRECTORY)
                lockFailure.shouldBeInstanceOf<FileResult.Failure>().failure.shouldBeInstanceOf<FileFailure.WrongKind>()
            }
            usingFiles { files ->
                val lock = gateway.plan().export[CatalogPaths.LOCK].orEmpty()
                files.writeText(CATALOG_DIRECTORY.resolve(CatalogPaths.LOCK), lock).getOrThrow()
                files.createDirectory(CATALOG_DIRECTORY.resolve(CatalogPaths.schemaOf(GATEWAY_ID, 1))).getOrThrow()
                files.previousCatalog(gateway, CATALOG_DIRECTORY).shouldBeInstanceOf<FileResult.Failure>()
            }
        }

        test("reads at most one byte past the limit of a lock") {
            usingFiles { files ->
                val oversized = "#".repeat(CatalogLimits.MAX_LOCK_SIZE + 2)
                files.writeText(CATALOG_DIRECTORY.resolve(CatalogPaths.LOCK), oversized).getOrThrow()
                val previous = files.previousCatalog(gateway, CATALOG_DIRECTORY).getOrThrow()
                previous.lock?.length shouldBe CatalogLimits.MAX_LOCK_SIZE + 1
                gateway.plan(previous).problems.map { problem -> problem.code } shouldContainExactly
                    listOf(CatalogViolationCodes.LOCK_TOO_LARGE)
            }
        }

        test("fails a write through the target as an exception") {
            usingFiles { files ->
                files.createDirectory(CATALOG_DIRECTORY.resolve(CatalogPaths.defaultsOf(GATEWAY_ID, 1))).getOrThrow()
                val failed = gateway.plan().write(files.catalogTarget(CATALOG_DIRECTORY))
                failed.shouldBeInstanceOf<CatalogWriting.Failed>().written.shouldBeEmpty()
            }
        }
    }

    context("the previous export") {
        test("holds at most the most schemas") {
            val schemas = (1..CatalogLimits.MAX_PREVIOUS_SCHEMAS).associate { index -> "s$index" to "" }
            CatalogPrevious(schemas = schemas).schemas.size shouldBe CatalogLimits.MAX_PREVIOUS_SCHEMAS
            shouldThrow<IllegalArgumentException> { CatalogPrevious(schemas = schemas + ("past" to "")) }
            CatalogPrevious(lock = "a") shouldBe CatalogPrevious(lock = "a")
            CatalogPrevious(lock = "a").hashCode() shouldBe CatalogPrevious(lock = "a").hashCode()
            CatalogPrevious.NONE shouldNotBe CatalogPrevious.NONE.schemas
            CatalogPrevious.NONE.toString() shouldBe "CatalogPrevious(hasLock=false, schemas=0)"
        }
    }
})
