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

import com.davils.katalog.core.path.Scheme
import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea

private const val SEPARATOR: Char = '/'
private const val SCHEME_SEPARATOR: String = "://"
private const val CURRENT: String = "."
private const val PARENT: String = ".."
private const val ALPHANUMERIC: String = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
private const val EXTRA_CHARACTERS: String = "._-"

internal object ResourceNames {
    fun isValid(area: ResourceArea, name: String): Boolean {
        if (name.isEmpty() || name.length > StoreLimits.MAX_RESOURCE_NAME_LENGTH) return false
        val scheme = schemeOf(name)
        val isConfigScheme = area == ResourceArea.Config && scheme != null && Scheme.isValid(scheme)
        val isSchemeAllowed = scheme == null || isConfigScheme
        return isSchemeAllowed && isPath(pathOf(name))
    }

    fun schemeOf(name: String): String? = name.substringBefore(SCHEME_SEPARATOR).takeIf { SCHEME_SEPARATOR in name }

    fun pathOf(name: String): String = name.substringAfter(SCHEME_SEPARATOR)

    fun isPath(path: String): Boolean = path.split(SEPARATOR).all(::isSegment)

    fun isSegment(segment: String): Boolean {
        val first = segment.firstOrNull() ?: return false
        return isAlphanumeric(first) && segment.all { character -> isAlphanumeric(character) || isExtra(character) }
    }

    fun child(area: ResourceArea, directory: String, name: String): Resource? {
        val parts = listOf(directory, name).filter(String::isNotEmpty)
        val joined = parts.joinToString(SEPARATOR.toString())
        return Resource.parseOrNull(area, joined)
    }

    fun resolve(base: Resource, location: String): Resource? {
        if (SCHEME_SEPARATOR in location) return Resource.parseOrNull(base.area, location)
        val isAbsolute = location.startsWith(SEPARATOR)
        val start = emptyList<String>().takeIf { isAbsolute } ?: segmentsOf(base.directory)
        val segments = normalised(start, location.split(SEPARATOR))
        val prefix = base.scheme?.let { scheme -> scheme + SCHEME_SEPARATOR }.orEmpty()
        val name = segments?.joinToString(SEPARATOR.toString())
        return name?.let { found -> Resource.parseOrNull(base.area, prefix + found) }
    }

    private fun normalised(start: List<String>, parts: List<String>): List<String>? {
        val segments = start.toMutableList()
        parts.filter { part -> part.isNotEmpty() && part != CURRENT }.forEach { part ->
            val isParent = part == PARENT
            if (isParent && segments.isEmpty()) return null
            if (isParent) segments.removeAt(segments.lastIndex)
            if (!isParent) segments += part
        }
        return segments
    }

    private fun segmentsOf(directory: String): List<String> = directory.split(SEPARATOR).filter(String::isNotEmpty)

    private fun isAlphanumeric(character: Char): Boolean = character in ALPHANUMERIC

    private fun isExtra(character: Char): Boolean = character in EXTRA_CHARACTERS
}
