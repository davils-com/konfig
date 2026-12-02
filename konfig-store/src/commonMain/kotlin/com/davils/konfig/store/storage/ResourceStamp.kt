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

package com.davils.konfig.store.storage

import com.davils.konfig.store.internal.Sha256
import kotlin.jvm.JvmInline

/**
 * The version of the content of a resource: the SHA-256 of the text last written to it, in lower-case hexadecimal,
 * or [ABSENT] for a resource that does not exist.
 *
 * A store compares stamps to recognise its own writes and to write only over what it read; a storage hands back
 * the stamp of the text that was written, whatever form it keeps the text in.
 *
 * @property value the hexadecimal digest, or `absent`.
 * @since 1.0.0
 */
@JvmInline
public value class ResourceStamp(public val value: String) {
    override fun toString(): String = value

    /**
     * Creates stamps.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The stamp of a resource that does not exist.
         *
         * @since 1.0.0
         */
        public val ABSENT: ResourceStamp = ResourceStamp("absent")

        /**
         * Returns the stamp of [text]: the SHA-256 of its UTF-8 bytes.
         *
         * @param text the text.
         * @return the stamp.
         * @since 1.0.0
         */
        public fun of(text: String): ResourceStamp = ResourceStamp(Sha256.hex(text.encodeToByteArray()))
    }
}
