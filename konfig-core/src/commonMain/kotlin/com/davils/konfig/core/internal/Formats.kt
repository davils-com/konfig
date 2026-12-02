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

package com.davils.konfig.core.internal

import com.davils.kaml.core.limit.YamlLimits
import com.davils.kaml.core.limit.yamlLimits
import com.davils.kaml.serialization.YamlFormat
import com.davils.kaml.serialization.yamlFormat
import com.davils.konfig.core.ConfigurationLimits
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.contextual

internal object Formats {
    private val REVEALING: SerializersModule = SerializersModule { contextual(SecretRevealing.serializer()) }

    fun masked(limits: YamlLimits): YamlFormat = formatOf(relaxed(limits), isRevealing = false)

    fun revealing(limits: YamlLimits): YamlFormat = formatOf(relaxed(limits), isRevealing = true)

    private fun relaxed(limits: YamlLimits): YamlLimits = yamlLimits(limits) {
        maximumDepth = ConfigurationLimits.HARD_DEPTH
        maximumNodes = ConfigurationLimits.HARD_NODES
        maximumInputLength = ConfigurationLimits.HARD_TEXT_LENGTH
        maximumOutputLength = ConfigurationLimits.HARD_TEXT_LENGTH
        maximumScalarLength = ConfigurationLimits.HARD_TEXT_LENGTH
    }

    private fun formatOf(limits: YamlLimits, isRevealing: Boolean): YamlFormat = yamlFormat {
        yaml { this.limits = limits }
        isUnknownKeyIgnored = true
        isDefaultEncoded = true
        hasExplicitNulls = true
        REVEALING.takeIf { isRevealing }?.let { module -> serializersModule = module }
    }
}
