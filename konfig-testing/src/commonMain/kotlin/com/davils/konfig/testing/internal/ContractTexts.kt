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

package com.davils.konfig.testing.internal

import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal object ContractTexts {
    const val MAX_SIZE: Long = 16_777_216L

    const val TEXT: String = "port: 1\n"

    const val OTHER: String = "port: 2\n"

    const val SERVER: String = "server.yaml"

    private const val CRLF: String = "\r\n"

    private const val LONG_LINES: Int = 200

    private const val LONG_VALUE: Int = 100

    val SHORT = 20.milliseconds

    val LONG = 10.seconds

    val EXACT: List<String> = listOf(
        "",
        "port: 1",
        listOf("# a comment", "host: \"größe ✓ 𝄞\"", "port: 1", "").joinToString(CRLF),
        listOf("not: [yaml", "\tindented:  ", "  trailing  ", "").joinToString("\n"),
        (0 until LONG_LINES).joinToString(
            separator = "\n",
            postfix = "\n",
        ) { index -> "key-$index: ${"v".repeat(LONG_VALUE)}" },
    )

    fun config(name: String): Resource = Resource(ResourceArea.Config, name)

    fun state(name: String): Resource = Resource(ResourceArea.State, name)

    suspend fun ConfigStorage.put(resource: Resource, text: String) {
        val written = write(resource = resource, text = text, ifUnchanged = null, isPrivate = false)
        expect("Writing $resource", written) toBe ResourceWrite.Written
    }

    suspend fun ConfigStorage.readOf(resource: Resource): ResourceRead = read(resource, MAX_SIZE)

    fun present(text: String): ResourceRead = ResourceRead.Present(text, ResourceStamp.of(text))

    fun ConfigStorage.canonical(resource: Resource, text: String): ResourceRead = present(canonicalOf(resource, text))

    suspend fun ConfigStorage.stampOf(resource: Resource): ResourceStamp =
        Expect.present(readOf(resource), "Reading $resource").stamp
}
