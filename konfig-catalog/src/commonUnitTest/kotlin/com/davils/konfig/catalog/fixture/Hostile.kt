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

package com.davils.konfig.catalog.fixture

import com.davils.kaml.serialization.annotation.YamlComment
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

internal const val HOSTILE_COMMENT: String = "Ends | the cell <script>alert(1)</script> [link](javascript:x) " +
    "`code` *b* _i_ &amp; ~x~"

private const val LF: String = "\n"

private const val CR: String = "\r"

private const val QUOTE: String = "\""

internal const val HOSTILE_DEFAULT: String = "a|b" +
    LF +
    "# heading" +
    CR +
    LF +
    "<img src=x onerror=y>" +
    QUOTE +
    "quote" +
    QUOTE +
    " " +
    """\ back""" +
    "\u2028sep" +
    "\u202Eflip"

@Serializable
@SerialName("Hostile")
internal data class Hostile(
    @YamlComment(HOSTILE_COMMENT)
    val note: String = HOSTILE_DEFAULT,
)
