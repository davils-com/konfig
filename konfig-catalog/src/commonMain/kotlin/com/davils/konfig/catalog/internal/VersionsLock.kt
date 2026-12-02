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
import com.davils.konfig.core.ConfigurationLimits
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.OrderedMap
import com.davils.kore.core.validation.violation.ViolationCode

internal object VersionsLock {
    const val HEADER: String = "format 1"
    const val HASH_LENGTH: Int = 64

    private const val LINE_BREAK: Char = '\n'
    private const val RETURN: String = "\r"
    private const val COMMENT: Char = '#'
    private const val SEPARATOR: Char = ' '
    private const val FIELDS: Int = 3
    private const val MAX_VERSION_DIGITS: Int = 10
    private const val HEX: String = "0123456789abcdef"
    private const val DIGITS: String = "0123456789"
    private const val INTRODUCTION: String =
        "# The frozen versions of the configuration catalog: the SHA-256 of the normalized schema of every exported " +
            $$"version, without description, title, examples, $comment and deprecated."
    private const val FORMAT_NOTE: String =
        "# Each line reads <id> <version> <sha256>. A released version never changes; never edit this file."
    private const val TOO_LARGE: String = "The lock is longer than the limit"
    private const val TOO_MANY_LINES: String = "The lock has more lines than the limit"
    private const val LINE_TOO_LONG: String = "The line is longer than the limit"
    private const val NO_HEADER: String = "The lock does not start with the line of its format"
    private const val MALFORMED: String = "The line is no comment and not of the form <id> <version> <sha256>"
    private const val DUPLICATE: String = "The line names a version of an id a second time"
    private const val TOO_MANY_PROBLEMS: String = "The lock has more problems than the limit; reading stopped"

    private val MESSAGES: Map<ViolationCode, String> = mapOf(
        CatalogViolationCodes.LOCK_INVALID_ID to "The line names no valid id of a configuration",
        CatalogViolationCodes.LOCK_INVALID_VERSION to "The line names no valid version",
        CatalogViolationCodes.LOCK_INVALID_HASH to "The line holds no SHA-256 of 64 lower-case hex digits",
    )

    fun render(versions: OrderedMap<String, OrderedMap<Int, String>>): String = buildString {
        appendLine(INTRODUCTION)
        appendLine(FORMAT_NOTE)
        appendLine(HEADER)
        val ids = versions.entries.sortedBy { (id, _) -> id }
        ids.forEach { (id, hashes) ->
            val locked = hashes.entries.sortedBy { (version, _) -> version }
            locked.forEach { (version, hash) ->
                appendLine("$id$SEPARATOR$version$SEPARATOR$hash")
            }
        }
    }

    fun parse(text: String): LockReading {
        if (text.length > CatalogLimits.MAX_LOCK_SIZE) {
            val problem = LockProblem(line = 0, code = CatalogViolationCodes.LOCK_TOO_LARGE, message = TOO_LARGE)
            return LockReading(OrderedMap(), listOf(problem))
        }
        val parser = Parser()
        parser.run(text)
        return LockReading(parser.versions, parser.problems)
    }

    private class Parser {
        val versions: OrderedMap<String, OrderedMap<Int, String>> = OrderedMap()
        val problems: MutableList<LockProblem> = mutableListOf()
        private var isHeaderSeen: Boolean = false
        private var isStopped: Boolean = false

        fun run(text: String) {
            var start = 0
            var number = 0
            while (!isStopped && start < text.length) {
                val end = text.indexOf(LINE_BREAK, start).takeIf { index -> index >= 0 } ?: text.length
                number += 1
                val line = text.substring(startIndex = start, endIndex = end)
                lineAt(number, line.removeSuffix(RETURN))
                start = end + 1
            }
            if (!isHeaderSeen) report(0, CatalogViolationCodes.LOCK_UNKNOWN_FORMAT, NO_HEADER)
        }

        private fun lineAt(number: Int, line: String) {
            val isOverflow = number > CatalogLimits.MAX_LOCK_LINES
            if (isOverflow) stop(0, CatalogViolationCodes.LOCK_TOO_MANY_LINES, TOO_MANY_LINES)
            val isTooLong = !isOverflow && line.length > CatalogLimits.MAX_LOCK_LINE_LENGTH
            if (isTooLong) report(number, CatalogViolationCodes.LOCK_LINE_TOO_LONG, LINE_TOO_LONG)
            val isComment = line.isBlank() || line.startsWith(COMMENT)
            val isContent = !isOverflow && !isTooLong && !isComment
            if (isContent) contentAt(number, line)
        }

        private fun contentAt(number: Int, line: String) {
            when (isHeaderSeen) {
                true -> entryAt(number, line)
                false -> headerAt(number, line)
            }
        }

        private fun headerAt(number: Int, line: String) {
            isHeaderSeen = line == HEADER
            if (!isHeaderSeen) stop(number, CatalogViolationCodes.LOCK_UNKNOWN_FORMAT, NO_HEADER)
        }

        private fun entryAt(number: Int, line: String) {
            val fields = line.split(SEPARATOR)
            if (fields.size != FIELDS) {
                report(number, CatalogViolationCodes.LOCK_MALFORMED_LINE, MALFORMED)
                return
            }
            val id = fields[0]
            val version = versionOf(fields[1])
            val hash = fields[2]
            val codes = listOfNotNull(
                CatalogViolationCodes.LOCK_INVALID_ID.takeIf { !Names.ID.matches(id) },
                CatalogViolationCodes.LOCK_INVALID_VERSION.takeIf { version == null },
                CatalogViolationCodes.LOCK_INVALID_HASH.takeIf { !isHash(hash) },
            )
            codes.forEach { code -> report(number, code, MESSAGES.getValue(code)) }
            val valid = version.takeIf { codes.isEmpty() } ?: return
            locked(number = number, id = id, version = valid, hash = hash)
        }

        private fun locked(number: Int, id: String, version: Int, hash: String) {
            val hashes = versions.getOrPut(id) { OrderedMap() }
            if (version in hashes) report(number, CatalogViolationCodes.LOCK_DUPLICATE_VERSION, DUPLICATE)
            hashes.getOrPut(version) { hash }
        }

        private fun versionOf(text: String): Int? {
            val isDigits = text.length in 1..MAX_VERSION_DIGITS && text.all { character -> character in DIGITS }
            val isCanonical = isDigits && text[0] != '0'
            val value = text.takeIf { isCanonical }?.toLong() ?: return null
            return value.toInt().takeIf { value <= ConfigurationLimits.MAX_VERSION }
        }

        private fun isHash(text: String): Boolean =
            text.length == HASH_LENGTH && text.all { character -> character in HEX }

        private fun stop(line: Int, code: ViolationCode, message: String) {
            report(line, code, message)
            isStopped = true
        }

        private fun report(line: Int, code: ViolationCode, message: String) {
            if (isStopped) return
            val isFull = problems.size >= CatalogLimits.MAX_LOCK_PROBLEMS
            val reported = LockProblem(line = line, code = code, message = message).takeIf { !isFull }
                ?: LockProblem(
                    line = line,
                    code = CatalogViolationCodes.LOCK_TOO_MANY_PROBLEMS,
                    message = TOO_MANY_PROBLEMS,
                )
            problems += reported
            isStopped = isFull
        }
    }
}
