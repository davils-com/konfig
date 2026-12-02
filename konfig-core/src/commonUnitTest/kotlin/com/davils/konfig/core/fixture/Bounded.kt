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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.violation.ViolationCode
import kotlinx.serialization.Serializable

private const val HIGHEST_PORT: Int = 65_535

@Serializable
internal data class Bounded(val port: Int = 80) : Validatable {
    override fun ValidationScope.validate() {
        if (port !in 1..HIGHEST_PORT) fail(::port, "must be a port", OUT_OF_RANGE)
    }

    companion object {
        val OUT_OF_RANGE: ViolationCode = ViolationCode("test.bounded.out-of-range")
    }
}
