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

import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite

internal class CrashingStorage(private val storage: ConfigStorage, private val crashAfter: Int?) :
    ConfigStorage by storage {
    var mutations: Int = 0

    val written: MutableList<Pair<String, Int>> = mutableListOf()

    fun lengthsOf(name: String): List<Int> {
        val matching = written.filter { (found, _) -> found == name }
        return matching.map { (_, length) -> length }
    }

    override suspend fun write(
        resource: Resource,
        text: String,
        ifUnchanged: ResourceStamp?,
        isPrivate: Boolean,
    ): ResourceWrite = mutated {
        written += resource.name to text.encodeToByteArray().size
        storage.write(
            resource = resource,
            text = text,
            ifUnchanged = ifUnchanged,
            isPrivate = isPrivate,
        )
    }

    override suspend fun delete(resource: Resource, ifUnchanged: ResourceStamp?): ResourceWrite =
        mutated { storage.delete(resource, ifUnchanged) }

    private suspend fun mutated(block: suspend () -> ResourceWrite): ResourceWrite {
        val count = mutations
        check(crashAfter?.let { limit -> count < limit } != false) { FakeKeyValueStore.CRASH }
        mutations += 1
        return block()
    }
}
