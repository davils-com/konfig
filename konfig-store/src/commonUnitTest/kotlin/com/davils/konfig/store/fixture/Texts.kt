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

package com.davils.konfig.store.fixture

import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.store.Config
import com.davils.konfig.store.ConfigStore
import com.davils.konfig.store.Opening
import com.davils.konfig.store.OpeningBuilder
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceWrite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

internal const val MAX_SIZE: Long = 1_048_576L

internal fun config(name: String): Resource = Resource(ResourceArea.Config, name)

internal fun state(name: String): Resource = Resource(ResourceArea.State, name)

internal fun linesOf(vararg lines: String): String = lines.joinToString(separator = "\n", postfix = "\n")

internal suspend fun ConfigStorage.textOf(resource: Resource): String? = when (val read = read(resource, MAX_SIZE)) {
    is ResourceRead.Present -> read.text
    ResourceRead.Absent, is ResourceRead.TooLarge, is ResourceRead.Failed -> null
}

internal suspend fun ConfigStorage.put(resource: Resource, text: String) {
    write(resource = resource, text = text, ifUnchanged = null, isPrivate = false) shouldBe ResourceWrite.Written
}

internal fun <T> Opening<T>.opened(): Config<T> = shouldBeInstanceOf<Opening.Opened<T>>().config

internal suspend fun <T> ConfigStore.opened(
    definition: ConfigDefinition<T>,
    block: OpeningBuilder.() -> Unit = {},
): Config<T> = open(definition = definition, block = block).opened()

internal suspend fun <T> ConfigStore.valueOf(definition: ConfigDefinition<T>): T = opened(definition).value.value

internal fun <T : Any> onlyWhen(isAffected: Boolean, result: T): T? = result.takeIf { isAffected }
