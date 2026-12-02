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

@file:OptIn(DavilsInternal::class)

package com.davils.konfig.catalog.internal

import com.davils.konfig.catalog.CatalogLimits
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText

internal object Markdown {
    private const val PUNCTUATION: String = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"
    private const val ESCAPE: Char = '\\'

    fun escaped(text: String): String {
        val shown = SafeText.text(text, CatalogLimits.MAX_DOCUMENTED_LENGTH)
        return buildString {
            shown.forEach { character ->
                if (character in PUNCTUATION) append(ESCAPE)
                append(character)
            }
        }
    }
}
