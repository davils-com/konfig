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

package com.davils.konfig.core.fixture

import com.davils.konfig.core.secret.Secret
import com.davils.konfig.core.secret.SecretResolution
import com.davils.konfig.core.secret.SecretResolver
import kotlinx.coroutines.delay
import kotlin.time.Duration

internal class FakeSecrets(
    override val scheme: String,
    private val secrets: Map<String, String> = emptyMap(),
    private val lease: Duration? = null,
    private val latency: Duration = Duration.ZERO,
) : SecretResolver {
    val requests: MutableList<String> = mutableListOf()

    override suspend fun resolve(locator: String): SecretResolution {
        requests += locator
        delay(latency)
        check(locator != FAILING) { "The vault is down" }
        val found = secrets[locator]?.let { value -> SecretResolution.Resolved(Secret(value), lease) }
        if (locator == BROKEN) return SecretResolution.Failed
        return found ?: SecretResolution.Missing
    }

    companion object {
        const val FAILING: String = "failing"

        const val BROKEN: String = "broken"
    }
}
