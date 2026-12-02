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
import com.davils.konfig.store.storage.ResourceChange
import com.davils.konfig.testing.ContractViolation
import com.davils.konfig.testing.internal.ContractTexts.config
import com.davils.konfig.testing.internal.ContractTexts.put
import com.davils.konfig.testing.storage.StorageCheck
import com.davils.konfig.testing.storage.StorageFixture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

private const val WARM: String = "warm.yaml"
private const val ATTEMPTS: Int = 100
private val POLL = 50.milliseconds

internal class WatchingChecks(fixture: StorageFixture) {
    private val group: CheckGroup = CheckGroup("watching", fixture)

    fun checks(): List<StorageCheck> = listOf(
        group.sharedCheck("reports a resource of the configuration that another writer wrote") { watcher, writer ->
            val server = config(ContractTexts.SERVER)
            observed(watcher, writer, server) { writer.put(server, ContractTexts.TEXT) }
        },
        group.sharedCheck("reports a resource of the configuration that another writer deleted") { watcher, writer ->
            val server = config(ContractTexts.SERVER)
            writer.put(server, ContractTexts.TEXT)
            observed(watcher, writer, server) { writer.delete(server, null) }
        },
    )

    private suspend fun observed(
        watcher: ConfigStorage,
        writer: ConfigStorage,
        resource: Resource,
        change: suspend () -> Unit,
    ) {
        coroutineScope {
            val warm = config(WARM)
            val warmth = CompletableDeferred<Unit>()
            val sighting = CompletableDeferred<Unit>()
            val watching = watched(watcher) { found ->
                if (found == ResourceChange.Changed(warm)) warmth.complete(Unit)
                val isReported = found == ResourceChange.Changed(resource) || found == ResourceChange.Resynchronized
                if (warmth.isCompleted && isReported) sighting.complete(Unit)
            }
            warmed(writer, warm, warmth)
            change()
            val isSeen = withTimeoutOrNull(ContractTexts.LONG) { sighting.await() } != null
            watching.cancelAndJoin()
            if (!isSeen) throw ContractViolation("The watch should report the change of $resource, but did not")
        }
    }

    private fun CoroutineScope.watched(storage: ConfigStorage, observer: (ResourceChange) -> Unit): Job =
        launch { storage.watch().collect { change -> observer(change) } }

    private suspend fun warmed(storage: ConfigStorage, warm: Resource, warmth: CompletableDeferred<Unit>) {
        var attempts = 0
        while (!warmth.isCompleted && attempts < ATTEMPTS) {
            attempts += 1
            storage.put(warm, "attempt: $attempts\n")
            delay(POLL)
        }
        if (!warmth.isCompleted) throw ContractViolation("The watch should report a written resource, but did not")
    }
}
