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

package com.davils.konfig.store.internal

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.store.fixture.WINDOW
import com.davils.konfig.store.fixture.linesOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf

private const val FONT_LINE: String = "font: serif"
private const val UI_LINE: String = "ui: 5"

private val WINDOW_AT: JsonPointer = JsonPointer.of("window")
private val NESTED_AT: JsonPointer = JsonPointer.of("ui", "window")
private val OUTER: String = linesOf("# kept", "window:", "  width: 1 # wide", "editor:", "  font: serif")
private const val MALFORMED: String = "window: [broken\n"
private const val SECTION: String = "width: 2\n"

class SectionsTest : FunSpec({
    val sections = Sections(WINDOW)

    context("extracting") {
        test("gives the whole text at the root") {
            sections.extract(OUTER, JsonPointer.ROOT) shouldBe SectionRead.Found(OUTER)
        }

        test("gives the part at its place, nothing for a missing part and refuses a malformed text") {
            sections.extract(OUTER, WINDOW_AT).shouldBeInstanceOf<SectionRead.Found>().text shouldContain "width: 1"
            sections.extract(OUTER, JsonPointer.of("missing")) shouldBe SectionRead.Missing
            sections.extract(MALFORMED, WINDOW_AT) shouldBe SectionRead.Malformed
            sections.extract("", WINDOW_AT) shouldBe SectionRead.Missing
            sections.extract(linesOf("a: 1", "---", "b: 2"), WINDOW_AT) shouldBe SectionRead.Malformed
        }
    }

    context("replacing") {
        test("replaces the whole text at the root or when there is nothing") {
            sections.replace(OUTER, JsonPointer.ROOT, SECTION) shouldBe SECTION
            sections.replace(null, WINDOW_AT, null) shouldBe null
        }

        test("edits only its part and keeps the comments") {
            val text = sections.replace(OUTER, WINDOW_AT, SECTION).orEmpty()
            text shouldContain "# kept"
            text shouldContain "width: 2 # wide"
            text shouldContain FONT_LINE
        }

        test("creates the part, also deep below, in a text that lacks it") {
            sections.replace(null, NESTED_AT, SECTION).orEmpty() shouldContain "ui:"
            val added = sections.replace(linesOf(UI_LINE, "other: 1"), NESTED_AT, SECTION).orEmpty()
            added shouldContain "width: 2"
            added shouldContain "other: 1"
        }

        test("removes its part and leaves the rest") {
            val text = sections.replace(OUTER, WINDOW_AT, null).orEmpty()
            text shouldNotContain "width"
            text shouldContain FONT_LINE
            val nested = linesOf("ui:", "  window:", "    width: 1", "  keep: 1")
            sections.replace(nested, NESTED_AT, null).orEmpty() shouldContain "keep: 1"
            sections.replace(linesOf(UI_LINE), NESTED_AT, null).orEmpty() shouldContain UI_LINE
        }

        test("writes the whole text anew when its edit cannot be applied") {
            val text = sections.replace(
                linesOf("editor:", "  font: serif", "window:", $$"  $version: 1"),
                WINDOW_AT,
                SECTION,
            )
            text.orEmpty() shouldContain "width: 2"
            text.orEmpty() shouldContain FONT_LINE
        }

        test("keeps the text as it is when the part or the text is malformed") {
            sections.replace(OUTER, WINDOW_AT, MALFORMED) shouldBe OUTER
            sections.replace(MALFORMED, WINDOW_AT, SECTION) shouldBe MALFORMED
        }
    }
})
