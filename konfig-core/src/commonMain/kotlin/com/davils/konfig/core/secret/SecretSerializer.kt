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

package com.davils.konfig.core.secret

import com.davils.konfig.core.internal.SecretRevealing
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * The serializer of [Secret]: a secret is a string.
 *
 * Encoding writes `SafeText.REDACTED` in place of the value, whatever format encodes it, so a model encoded for a
 * log, a response or a template never shows a secret. Only the configuration itself encodes the value, and only
 * internally, to resolve, compare and plan. Decoding reads the string as the value.
 *
 * A secret is recognised by the identity of [descriptor], so a serializer of another type with the same serial
 * name is not taken for one.
 *
 * @since 1.0.0
 */
public object SecretSerializer : KSerializer<Secret> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("com.davils.konfig.core.secret.Secret", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Secret) {
        val isRevealed = encoder.serializersModule.getContextual(SecretRevealing::class) != null
        encoder.encodeString(value.reveal().takeIf { isRevealed } ?: SafeText.REDACTED)
    }

    override fun deserialize(decoder: Decoder): Secret = Secret(decoder.decodeString())
}
