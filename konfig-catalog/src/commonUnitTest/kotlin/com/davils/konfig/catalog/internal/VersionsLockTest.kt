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

@file:OptIn(DavilsInternal::class)

package com.davils.konfig.catalog.internal

import com.davils.konfig.catalog.CatalogLimits
import com.davils.konfig.catalog.CatalogViolationCodes
import com.davils.konfig.catalog.LockProblem
import com.davils.konfig.catalog.fixture.HEADER
import com.davils.konfig.catalog.fixture.lockOf
import com.davils.konfig.catalog.fixture.lockOfLines
import com.davils.konfig.core.ConfigurationLimits
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.OrderedMap
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kore.testing.HostileFragments
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

private val HASH: String = "a".repeat(VersionsLock.HASH_LENGTH)
private val OTHER_HASH: String = "b".repeat(VersionsLock.HASH_LENGTH)
private const val FILLER: Int = 200
private val ENTRY: String = "gateway 1 $HASH"
private const val GATEWAY: String = "gateway"
private const val CRLF: String = "\r\n"

private fun codesOf(text: String): List<ViolationCode> = VersionsLock.parse(text).problems.map(LockProblem::code)

private fun longestLock(): String = buildString {
    append(HEADER)
    while (length < CatalogLimits.MAX_LOCK_SIZE) {
        val room = minOf(a = CatalogLimits.MAX_LOCK_SIZE - length, b = FILLER)
        when (room == 1) {
            true -> append('\n')
            false -> append("#".padEnd(length = room - 1, padChar = 'x')).append('\n')
        }
    }
}

class VersionsLockTest : FunSpec({
    context("a lock") {
        test("reads what it renders") {
            val versions = OrderedMap<String, OrderedMap<Int, String>>()
            versions.getOrPut("zeta") { OrderedMap() }[1] = HASH
            val gateway = versions.getOrPut(GATEWAY) { OrderedMap() }
            gateway[2] = OTHER_HASH
            gateway[1] = HASH
            val text = VersionsLock.render(versions)
            text.lines().drop(2) shouldContainExactly
                listOf(VersionsLock.HEADER, ENTRY, "gateway 2 $OTHER_HASH", "zeta 1 $HASH", "")
            val reading = VersionsLock.parse(text)
            reading.problems.shouldBeEmpty()
            reading.highestOf(GATEWAY) shouldBe 2
            reading.hashOf(GATEWAY, 2) shouldBe OTHER_HASH
            reading.highestOf("other") shouldBe null
            reading.hashOf("other", 1) shouldBe null
        }

        test("skips comments, blank lines and carriage returns") {
            val text = listOf("# note", "", VersionsLock.HEADER, "# more\n   ", ENTRY, "").joinToString(CRLF)
            val reading = VersionsLock.parse(text)
            reading.problems.shouldBeEmpty()
            reading.hashOf(GATEWAY, 1) shouldBe HASH
        }

        test("needs the line of its format first") {
            codesOf("") shouldContainExactly listOf(CatalogViolationCodes.LOCK_UNKNOWN_FORMAT)
            codesOf("# only a comment\n") shouldContainExactly listOf(CatalogViolationCodes.LOCK_UNKNOWN_FORMAT)
            val problems = VersionsLock.parse(listOf("# c", "format 2", "gateway 1 x", "").joinToString("\n")).problems
            problems.map { problem -> problem.line } shouldContainExactly listOf(2)
            problems.single().toString() shouldBe "LockProblem(line=2, konfig.catalog.lock-unknown-format)"
        }

        test("refuses a line not of three fields") {
            listOf("gateway 1", "gateway 1 $HASH x", "gateway  1 $HASH").forEach { line ->
                codesOf(lockOf(line)) shouldContainExactly listOf(CatalogViolationCodes.LOCK_MALFORMED_LINE)
            }
        }

        test("refuses an invalid id, version or hash and names each") {
            codesOf(lockOf("Gate_Way 0 ABC")) shouldContainExactly listOf(
                CatalogViolationCodes.LOCK_INVALID_ID,
                CatalogViolationCodes.LOCK_INVALID_VERSION,
                CatalogViolationCodes.LOCK_INVALID_HASH,
            )
            val invalid = listOf("01", "x1", "", "99999999999", "${ConfigurationLimits.MAX_VERSION + 1}")
            invalid.forEach { version ->
                codesOf(lockOf("gateway $version $HASH")) shouldContainExactly
                    listOf(CatalogViolationCodes.LOCK_INVALID_VERSION)
            }
            codesOf(lockOf("gateway ${ConfigurationLimits.MAX_VERSION} $HASH")).shouldBeEmpty()
            codesOf(lockOf("gateway 1 ${HASH.drop(1)}")) shouldContainExactly
                listOf(CatalogViolationCodes.LOCK_INVALID_HASH)
        }

        test("refuses a version named twice and keeps the first hash") {
            val reading = VersionsLock.parse(lockOf(ENTRY, "gateway 1 $OTHER_HASH"))
            reading.problems.map(LockProblem::code) shouldContainExactly
                listOf(CatalogViolationCodes.LOCK_DUPLICATE_VERSION)
            reading.hashOf(GATEWAY, 1) shouldBe HASH
        }
    }

    context("the limits") {
        test("take a lock of the longest length and refuse a longer one") {
            val longest = longestLock()
            longest.length shouldBe CatalogLimits.MAX_LOCK_SIZE
            codesOf(longest).shouldBeEmpty()
            codesOf("$longest#") shouldContainExactly listOf(CatalogViolationCodes.LOCK_TOO_LARGE)
        }

        test("take the most lines and refuse one more") {
            val most = HEADER + "#\n".repeat(CatalogLimits.MAX_LOCK_LINES - 1)
            codesOf(most).shouldBeEmpty()
            codesOf("$most#\n") shouldContainExactly listOf(CatalogViolationCodes.LOCK_TOO_MANY_LINES)
        }

        test("take the longest line and refuse a longer one") {
            val longest = "#".repeat(CatalogLimits.MAX_LOCK_LINE_LENGTH)
            codesOf(lockOf(longest)).shouldBeEmpty()
            codesOf(lockOf("$longest#")) shouldContainExactly listOf(CatalogViolationCodes.LOCK_LINE_TOO_LONG)
        }

        test("report the most problems and stop after one more") {
            val most = List(CatalogLimits.MAX_LOCK_PROBLEMS) { "bad" }
            codesOf(lockOfLines(most)).size shouldBe CatalogLimits.MAX_LOCK_PROBLEMS
            val lines = buildList {
                addAll(most)
                add("bad")
                add("bad")
            }
            val past = codesOf(lockOfLines(lines))
            past.size shouldBe CatalogLimits.MAX_LOCK_PROBLEMS + 1
            past.last() shouldBe CatalogViolationCodes.LOCK_TOO_MANY_PROBLEMS
        }
    }

    context("hostile input") {
        test("never throws and stays within the most problems") {
            checkAll(Arb.string()) { text ->
                VersionsLock.parse(text).problems.size shouldBeLessThanOrEqual CatalogLimits.MAX_LOCK_PROBLEMS + 1
            }
            val fragments = Arb.element(
                HostileFragments.all + listOf(VersionsLock.HEADER, " ", "\n", "1", HASH, GATEWAY),
            )
            checkAll(Arb.list(fragments, 0..LINES)) { parts ->
                val reading = VersionsLock.parse(parts.joinToString(separator = ""))
                reading.problems.size shouldBeLessThanOrEqual CatalogLimits.MAX_LOCK_PROBLEMS + 1
                reading.problems.forEach { problem -> problem.message.contains(HASH) shouldBe false }
            }
        }
    }
}) {
    private companion object {
        const val LINES: Int = 40
    }
}
