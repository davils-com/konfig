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

package com.davils.konfig.store.internal

import com.davils.kaml.core.limit.yamlLimits
import com.davils.kaml.serialization.YamlDecoding
import com.davils.kaml.serialization.YamlFormat
import com.davils.kaml.serialization.yamlFormat
import com.davils.konfig.store.StoreLimits
import com.davils.kore.core.failure.contained
import kotlinx.serialization.KSerializer

private const val NODES: Long = 4_000_000L

internal object StateFormat {
    private val format: YamlFormat = yamlFormat {
        yaml {
            limits = yamlLimits {
                maximumInputLength = StoreLimits.MAX_MANIFEST_LENGTH
                maximumOutputLength = StoreLimits.MAX_MANIFEST_LENGTH
                maximumScalarLength = StoreLimits.MAX_MANIFEST_LENGTH
                maximumNodes = NODES
            }
        }
        isDefaultEncoded = true
    }

    fun <T> encoded(serializer: KSerializer<T>, value: T): String = format.encodeToString(serializer, value)

    fun <T> encodedWithin(serializer: KSerializer<T>, value: T, limit: Long): String? {
        val text = contained { format.encodeToString(serializer, value) }.getOrNull()
        return text?.takeIf { found -> found.encodeToByteArray().size <= limit }
    }

    fun <T> decoded(serializer: KSerializer<T>, text: String): T? {
        val decoding = format.decodeOrFailure(serializer, text) as? YamlDecoding.Decoded<T> ?: return null
        return decoding.value
    }
}
