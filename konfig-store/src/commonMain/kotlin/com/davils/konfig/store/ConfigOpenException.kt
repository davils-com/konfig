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

package com.davils.konfig.store

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText

/**
 * Thrown by [ConfigStore.openOrThrow] when a configuration cannot be opened.
 *
 * The message names the configuration and the kind of [opening], never a text, a value or a secret; [opening] holds
 * the diagnostics, the resource or the failure of the storage for whoever handles the exception.
 *
 * @property id the id of the configuration.
 * @property opening the result of the open, never [Opening.Opened].
 * @since 1.0.0
 */
public class ConfigOpenException internal constructor(public val id: String, public val opening: Opening<*>) :
    IllegalStateException("The configuration ${SafeText.quoted(id)} cannot be opened: it is ${kindOf(opening)}")

private fun kindOf(opening: Opening<*>): String = when (opening) {
    is Opening.Opened -> "open"
    is Opening.Invalid -> "invalid"
    is Opening.Corrupt -> "corrupt"
    is Opening.TooNew -> "too new"
    is Opening.Unavailable -> "unavailable"
}
