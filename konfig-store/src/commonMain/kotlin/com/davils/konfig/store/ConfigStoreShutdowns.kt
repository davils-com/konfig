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

package com.davils.konfig.store

import com.davils.knot.shutdown.ShutdownPhase
import com.davils.knot.shutdown.ShutdownPlanBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_NAME: String = "configuration-store"

/**
 * Declares the task that closes [store] in [ShutdownPhase.Stop], so that coalesced updates are written before the
 * file system and the other resources are released in the phases after it.
 *
 * @param store the store, which [ConfigStore.close] closes for good.
 * @param timeout how long closing may take; 5 seconds by default.
 * @param name the name of the task.
 * @since 1.0.0
 */
public fun ShutdownPlanBuilder<*>.configStore(
    store: ConfigStore,
    timeout: Duration = 5.seconds,
    name: String = DEFAULT_NAME,
) {
    stop {
        task(name) {
            this.timeout = timeout
            action { store.close() }
        }
    }
}
