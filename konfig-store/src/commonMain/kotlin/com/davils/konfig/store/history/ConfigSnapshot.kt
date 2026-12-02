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

package com.davils.konfig.store.history

import com.davils.konfig.core.change.ConfigChangeCause
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.text.SafeText
import kotlin.time.Instant

/**
 * A snapshot of the history of a configuration: the texts of its resources as they were before a write, or when a
 * backup was taken.
 *
 * A snapshot names its resources but never shows their texts.
 *
 * @property id the id, a version 7 UUID.
 * @property at when it was taken.
 * @property cause the change whose old texts it keeps, or `null` for a backup.
 * @property label the label of a backup, or `null`.
 * @property version the version of the definition that took it.
 * @since 1.0.0
 */
public class ConfigSnapshot internal constructor(
    public val id: String,
    public val at: Instant,
    public val cause: ConfigChangeCause?,
    public val label: String?,
    public val version: Int,
    resources: List<String>,
) {
    /**
     * The names of the resources it keeps.
     *
     * @since 1.0.0
     */
    public val resources: List<String> = resources.immutableList()

    private val facts: List<Any?> get() = listOf(id, at, cause, label, version, resources)

    override fun equals(other: Any?): Boolean = other is ConfigSnapshot && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String {
        val shownLabel = label?.let { found -> ", label=${SafeText.quoted(found)}" }.orEmpty()
        return "ConfigSnapshot($id, at=$at, cause=${cause ?: "backup"}$shownLabel, version=$version)"
    }
}
