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

import com.davils.katalog.core.file.FileFailure
import com.davils.konfig.store.ConfigUpdate
import com.davils.konfig.store.fixture.firstOf
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.storage.StorageFailure
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.yield

private const val CHUNK: Int = 64
private const val UPDATES: Int = 3

class HelpersTest : FunSpec({
    coroutineTestScope = true

    context("the fan-out of updates") {
        test("replaces what a slow collector cannot hold by one resynchronisation") {
            val fanout = Fanout(capacity = 1)
            val updates = coroutineScope {
                val collected = async(start = CoroutineStart.UNDISPATCHED) { fanout.subscribe().firstOf(UPDATES) }
                val changed = ConfigUpdate.Changed(emptyList())
                fanout.publish(changed)
                fanout.publish(changed)
                fanout.publish(changed)
                yield()
                fanout.publish(changed)
                collected.await()
            }
            updates shouldBe listOf(
                ConfigUpdate.Changed(emptyList()),
                ConfigUpdate.Resynchronized,
                ConfigUpdate.Changed(emptyList()),
            )
        }
    }

    context("the failures of the file system") {
        test("count an existing target as a conflict") {
            FileFailures.isConflict(FileFailure.AlreadyExists) shouldBe true
            FileFailures.isConflict(FileFailure.NotFound) shouldBe false
            FileFailures.of(
                FileFailure.NotFound,
            ) shouldBe StorageFailure.Failed
        }
    }

    context("the leaves of a text") {
        test("keep a mapping whole when its keys or values are no plain mapping") {
            val leaves = TextLeaves(CHUNK)
            listOf("? [x]\n: 1\n", "!t a: 1\n", "&k a: 1\n", "'quoted': 1\n").forEach { text ->
                leaves.encoded(text, isRaw = false).isRaw shouldBe true
            }
            val nested = leaves.encoded(linesOf("a: !t", "  b: 1"), isRaw = false)
            nested.leaves.map { leaf -> leaf.tokens } shouldBe listOf(listOf("a"))
            KeyCodec.unescaped(KeyCodec.escaped("é:ü")) shouldBe "é:ü"
        }
    }
})
