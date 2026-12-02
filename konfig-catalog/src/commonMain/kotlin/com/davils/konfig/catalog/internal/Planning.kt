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

import com.davils.konfig.catalog.CatalogDecision
import com.davils.konfig.catalog.CatalogExport
import com.davils.konfig.catalog.CatalogFile
import com.davils.konfig.catalog.CatalogPaths
import com.davils.konfig.catalog.CatalogPrevious
import com.davils.konfig.catalog.ConfigCatalog
import com.davils.konfig.catalog.ExportPlan
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.OrderedMap
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

internal class Planning(private val catalog: ConfigCatalog, private val previous: CatalogPrevious) {
    fun plan(): ExportPlan {
        val reading = LockReading.of(previous.lock)
        val isReadable = reading.problems.isEmpty()
        val lock = reading.takeIf { isReadable } ?: LockReading.empty()
        val sorted = catalog.entries.sortedBy { entry -> entry.id }
        val rendered = sorted.map { entry -> Rendering.rendered(entry, catalog.application) }
        val decisions = when (isReadable) {
            true -> decisionsOf(lock, rendered)
            false -> emptyList()
        }
        val files = rendered.flatMap(RenderedEntry::files) +
            listOf(
                CatalogFile(path = CatalogPaths.INDEX, text = indexOf(rendered)),
                CatalogFile(path = CatalogPaths.LOCK, text = lockOf(lock, rendered)),
            )
        return ExportPlan(
            application = catalog.application,
            decisions = decisions,
            problems = reading.problems,
            export = CatalogExport(files),
        )
    }

    private fun decisionsOf(lock: LockReading, rendered: List<RenderedEntry>): List<CatalogDecision> {
        val decisions = Decisions(lock, previous)
        val decided = rendered.map(decisions::decided) + decisions.removed(catalog)
        return decided.sortedBy(CatalogDecision::id)
    }

    private fun indexOf(rendered: List<RenderedEntry>): String {
        val index = buildJsonObject {
            put(key = "format", value = INDEX_FORMAT)
            put(key = "application", value = catalog.application)
            putJsonArray("entries") { rendered.forEach { entry -> addJsonObject { indexed(entry) } } }
            val retired = catalog.retired.sorted()
            putJsonArray("retired") { retired.forEach { id -> add(id) } }
        }
        return CanonicalJson.pretty(index)
    }

    private fun JsonObjectBuilder.indexed(rendered: RenderedEntry) {
        val id = rendered.id
        val version = rendered.version
        put(key = "id", value = id)
        put(key = "version", value = version)
        put(key = "owner", value = rendered.entry.owner ?: catalog.application)
        put(key = "location", value = rendered.entry.location)
        put(key = "defaults", value = CatalogPaths.defaultsOf(id, version))
        put(key = "schema", value = CatalogPaths.schemaOf(id, version))
        put(key = "documentation", value = CatalogPaths.documentationOf(id, version))
    }

    private fun lockOf(lock: LockReading, rendered: List<RenderedEntry>): String {
        val merged = OrderedMap<String, OrderedMap<Int, String>>()
        lock.versions.entries.forEach { (id, hashes) ->
            val copied = merged.getOrPut(id) { OrderedMap() }
            hashes.entries.forEach { (version, hash) -> copied[version] = hash }
        }
        rendered.forEach { entry ->
            val hashes = merged.getOrPut(entry.id) { OrderedMap() }
            hashes.getOrPut(entry.version) { entry.hash }
        }
        return VersionsLock.render(merged)
    }

    private companion object {
        const val INDEX_FORMAT: Int = 1
    }
}
