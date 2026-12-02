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

package com.davils.konfig.core

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.validate
import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer

private const val VALUE: String = "value"

/**
 * Defines the configuration [id] of the model [serializer] describes.
 *
 * ```kotlin
 * @Serializable
 * data class Server(val host: String = "localhost", @RequiresRestart val port: Int = 8080)
 *
 * val server = configuration<Server>("server") {
 *     version = 2
 *     migration(from = 1) { up { rename(JsonPointer.of("address"), "host") } }
 *     policies { onUnknown = OnUnknown.Fail }
 * }
 * ```
 *
 * A definition does no I/O: a store reads and writes its texts. The defaults of a configuration are the ones the
 * application hands to a resolver, or else the defaults of the model; a property without a default is listed in
 * [ConfigDefinition.required] and must be set by a text, never by an invented placeholder.
 *
 * @param T the type of the model.
 * @param id the lower-case kebab id, such as `server`, of at most [ConfigurationLimits.MAX_ID_LENGTH] characters.
 * @param serializer the serializer of the model, a class.
 * @param block declares the version, the migrations, the policies, the limits and the validation.
 * @return the definition.
 * @throws com.davils.kore.core.validation.report.ValidationException if the declaration breaks a rule; the report
 * lists every problem.
 * @since 1.0.0
 */
public fun <T> configuration(
    id: String,
    serializer: KSerializer<T>,
    block: ConfigDefinitionBuilder<T>.() -> Unit = {},
): ConfigDefinition<T> {
    val builder = ConfigDefinitionBuilder(id, serializer)
    builder.block()
    return builder.build()
}

/**
 * Defines the configuration [id] of the model [T]; see the overload with a serializer.
 *
 * @param T the type of the model.
 * @param id the lower-case kebab id.
 * @param block declares the version, the migrations, the policies, the limits and the validation.
 * @return the definition.
 * @throws com.davils.kore.core.validation.report.ValidationException if the declaration breaks a rule.
 * @since 1.0.0
 */
public inline fun <reified T> configuration(
    id: String,
    noinline block: ConfigDefinitionBuilder<T>.() -> Unit = {},
): ConfigDefinition<T> = configuration(id = id, serializer = serializer<T>(), block = block)

/**
 * Validates a decoded value with its own rules of Kore, for a model that is [Validatable].
 *
 * @since 1.0.0
 */
public fun <T : Validatable> ConfigDefinitionBuilder<T>.validated() {
    validation { value -> include(value.validate(VALUE).violations) }
}
