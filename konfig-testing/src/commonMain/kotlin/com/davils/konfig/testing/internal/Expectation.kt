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

import com.davils.konfig.testing.ContractViolation

private const val NOTHING: String = "nothing"

internal class Expectation<T>(private val what: String, private val actual: T) {
    infix fun toBe(expected: T) {
        if (actual != expected) throw ContractViolation("$what should be ${shown(expected)}, but was ${shown(actual)}")
    }

    private fun shown(value: Any?): String = value?.toString() ?: NOTHING
}

internal fun <T> expect(what: String, actual: T): Expectation<T> = Expectation(what, actual)
