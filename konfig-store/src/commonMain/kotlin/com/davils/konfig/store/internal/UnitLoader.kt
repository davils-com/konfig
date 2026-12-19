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

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.katalog.core.path.Glob
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.document.ConfigDocument
import com.davils.konfig.core.document.ConfigDocuments
import com.davils.konfig.core.document.ConfigInclude
import com.davils.konfig.core.document.DocumentParsing
import com.davils.konfig.core.layer.LayerRole
import com.davils.konfig.core.migration.MigrationOutcome
import com.davils.konfig.store.OnNewer
import com.davils.konfig.store.OpeningOptions
import com.davils.konfig.store.ScopeOptions
import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.StoreViolationCodes
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.kore.core.validation.violation.Severity
import com.davils.kore.core.validation.violation.ViolationCode

private const val YAML: String = ".yaml"
private const val SEPARATOR: Char = '/'
private const val SCHEME_SEPARATOR: String = "://"
private val GLOB_CHARACTERS: Set<Char> = setOf('*', '?', '[', '{')
private val EMPTY: YamlNode = yamlMapping(emptyList())
private val INCLUDE_POINTER: JsonPointer = JsonPointer.of(ConfigDocuments.INCLUDE_KEY)

internal class UnitLoader<T>(
    private val context: StoreContext,
    private val definition: ConfigDefinition<T>,
    private val options: OpeningOptions,
    private val isUsed: (ScopeOptions) -> Boolean = { _ -> true },
) {
    private val sections: Sections = Sections(definition)

    suspend fun load(): Loading {
        val run = Run()
        val (used, skipped) = options.scopes.partition(isUsed)
        skipped.forEach(run::skip)
        used.forEach { scope -> run.scope(scope) }
        return run.outcome()
    }

    private data class Request(
        val resource: Resource,
        val scope: ScopeOptions,
        val role: LayerRole,
        val isOptional: Boolean,
        val profile: String? = null,
        val layerAt: JsonPointer = JsonPointer.ROOT,
        val inherited: Int? = null,
        val chain: List<Resource> = emptyList(),
    )

    private inner class Run {
        private val units: MutableList<LoadedUnit> = mutableListOf()
        private val diagnostics: MutableList<ConfigDiagnostic> = mutableListOf()
        private val watched: MutableSet<Resource> = linkedSetOf()
        private var fatal: Loading? = null
        private var readCount: Int = 0

        fun outcome(): Loading {
            val invalid = Loading.Invalid(diagnostics.toList()).takeIf { diagnostics.any(ConfigDiagnostic::isError) }
            return fatal ?: invalid ?: Loading.Loaded(units.toList(), watched.toSet(), diagnostics.toList())
        }

        fun skip(scope: ScopeOptions) {
            val root = Resource(ResourceArea.Config, scope.resource)
            watched += root
            watched += options.profiles.mapNotNull { profile -> profileOf(root, profile) }
        }

        suspend fun scope(scope: ScopeOptions) {
            val root = Resource(ResourceArea.Config, scope.resource)
            tree(Request(resource = root, scope = scope, role = LayerRole.Root, isOptional = true))
            options.profiles.forEach { profile ->
                val resource = profileOf(root, profile) ?: return@forEach
                tree(
                    Request(
                        resource = resource,
                        scope = scope,
                        role = LayerRole.Profile,
                        isOptional = true,
                        profile = profile,
                    ),
                )
            }
        }

        private suspend fun tree(request: Request) {
            val problem = limitOf(request)
            problem?.let { found -> diagnostics += found }
            if (fatal != null || problem != null) return
            watched += request.resource
            when (val read = context.storage.read(request.resource, context.configuration.maxResourceSize)) {
                is ResourceRead.Present -> {
                    readCount += 1
                    present(request, read)
                }

                ResourceRead.Absent -> {
                    missing(request, outer = null, stamp = ResourceStamp.ABSENT)
                }

                is ResourceRead.TooLarge -> {
                    diagnostics += problemOf(StoreViolationCodes.TOO_LARGE, TOO_LARGE)
                }

                is ResourceRead.Failed -> {
                    fatal = Loading.Unavailable(request.resource, read.failure)
                }
            }
        }

        private fun limitOf(request: Request): ConfigDiagnostic? {
            val limits = definition.limits
            val isCycle = request.resource in request.chain
            val isTooDeep = request.chain.size > limits.maxIncludeDepth
            val isTooMany = readCount >= limits.maxFiles
            val cycle = problemOf(StoreViolationCodes.INCLUDE_CYCLE, CYCLE).takeIf { isCycle }
            val message = TOO_DEEP.takeIf { isTooDeep } ?: TOO_MANY.takeIf { isTooMany }
            return cycle ?: message?.let { found -> problemOf(StoreViolationCodes.INCLUDE_LIMIT, found) }
        }

        private fun missing(request: Request, outer: String?, stamp: ResourceStamp) {
            if (request.role == LayerRole.Root) {
                units += unitOf(request = request, outer = outer, stamp = stamp, document = null, content = EMPTY)
            }
            if (request.role == LayerRole.Include && !request.isOptional) {
                diagnostics += problemOf(StoreViolationCodes.INCLUDE_MISSING, "An included resource is missing")
            }
        }

        private suspend fun present(request: Request, read: ResourceRead.Present) {
            when (val section = sections.extract(read.text, request.scope.at)) {
                is SectionRead.Found -> {
                    parsed(request, read, section.text)
                }

                SectionRead.Missing -> {
                    missing(request, outer = read.text, stamp = read.stamp)
                }

                SectionRead.Malformed -> {
                    val problem = problemOf(ConfigurationViolationCodes.SYNTAX, "The resource is no valid YAML")
                    fatal = Loading.Corrupt(
                        resource = request.resource,
                        text = read.text,
                        stamp = read.stamp,
                        diagnostics = listOf(problem),
                        isWritable = !request.scope.isReadOnly,
                    )
                }
            }
        }

        private suspend fun parsed(request: Request, read: ResourceRead.Present, text: String) {
            val origin = LoadedUnit.originOf(request.resource, request.scope, request.profile)
            when (val parsing = ConfigDocuments.parse(definition, origin, text)) {
                is DocumentParsing.Parsed -> {
                    documented(request, read, parsing.document)
                }

                is DocumentParsing.Failed -> {
                    val corrupt = Loading.Corrupt(
                        resource = request.resource,
                        text = read.text,
                        stamp = read.stamp,
                        diagnostics = parsing.diagnostics,
                        isWritable = !request.scope.isReadOnly,
                    )
                    if (parsing.isTooLarge) diagnostics += parsing.diagnostics
                    if (!parsing.isTooLarge) fatal = corrupt
                }
            }
        }

        private suspend fun documented(request: Request, read: ResourceRead.Present, document: ConfigDocument) {
            val isBlank = document.content == EMPTY
            val fallback = definition.version.takeIf { isBlank } ?: definition.unversioned
            val version = document.version ?: request.inherited ?: fallback
            document.includes.forEach { include ->
                included(request = request, document = document, include = include, version = version)
            }
            if (version > definition.version) {
                newer(request = request, read = read, document = document, version = version)
                return
            }
            val migration = definition.migrations.migrate(
                content = document.content,
                from = version,
                to = definition.version,
                at = request.layerAt,
            )
            when (migration) {
                is MigrationOutcome.Migrated -> {
                    val unit = unitOf(
                        request = request,
                        outer = read.text,
                        stamp = read.stamp,
                        document = document,
                        content = migration.content,
                    )
                    units += unit.copy(storedVersion = version, isMigrated = version < definition.version)
                }

                is MigrationOutcome.Failed -> {
                    diagnostics += migration.diagnostic
                }
            }
        }

        private fun newer(request: Request, read: ResourceRead.Present, document: ConfigDocument, version: Int) {
            if (options.onNewer == OnNewer.Fail) {
                fatal = Loading.TooNew(resource = request.resource, stored = version)
                return
            }
            val unit = unitOf(
                request = request,
                outer = read.text,
                stamp = read.stamp,
                document = document,
                content = document.content,
            )
            units += unit.copy(storedVersion = version, isNewer = true)
        }

        private suspend fun included(request: Request, document: ConfigDocument, include: ConfigInclude, version: Int) {
            val targets = targetsOf(request.resource, include)
            if (targets == null) {
                diagnostics += ConfigDiagnostic(
                    pointer = JsonPointer.ROOT,
                    code = StoreViolationCodes.INCLUDE_DENIED,
                    severity = Severity.Error,
                    message = "An include reaches outside the allowed places",
                    location = document.locationOf(INCLUDE_POINTER),
                )
                return
            }
            val isGlob = isGlob(include.location)
            targets.forEach { target ->
                tree(
                    Request(
                        resource = target,
                        scope = request.scope,
                        role = LayerRole.Include,
                        isOptional = include.isOptional || isGlob,
                        profile = request.profile,
                        layerAt = JsonPointer.of(request.layerAt.tokens + include.at.tokens),
                        inherited = version,
                        chain = request.chain + request.resource,
                    ),
                )
            }
        }

        private suspend fun targetsOf(base: Resource, include: ConfigInclude): List<Resource>? {
            val location = include.location
            if (!isGlob(location)) return allowed(base, ResourceNames.resolve(base, location))?.let(::listOf)
            val pattern = location.substringAfterLast(SEPARATOR)
            val glob = Glob.parseOrNull(pattern)
            val anchor = ResourceNames.resolve(base, location.dropLast(pattern.length) + PLACEHOLDER)
            val isLocal = SCHEME_SEPARATOR !in location && anchor?.scheme == null
            val local = anchor?.run { directory.takeIf { isLocal && glob != null } }
            return glob?.takeIf { local != null }?.let { found -> matched(local.orEmpty(), found) }
        }

        private suspend fun matched(directory: String, glob: Glob): List<Resource> =
            when (val listing = context.storage.list(ResourceArea.Config, directory)) {
                is ResourceListing.Listed -> {
                    val names = listing.names.filter(glob::matchesName)
                    val resources = names.mapNotNull { name ->
                        ResourceNames.child(
                            ResourceArea.Config,
                            directory,
                            name,
                        )
                    }
                    resources.take(StoreLimits.MAX_LISTED_RESOURCES)
                }

                is ResourceListing.Failed -> {
                    fatal = Loading.Unavailable(null, listing.failure)
                    emptyList()
                }
            }

        private fun allowed(base: Resource, target: Resource?): Resource? {
            val scheme = target?.scheme ?: return target
            val isAllowed = scheme == base.scheme || scheme in options.includeSchemes
            return target.takeIf { isAllowed }
        }

        private fun unitOf(
            request: Request,
            outer: String?,
            stamp: ResourceStamp,
            document: ConfigDocument?,
            content: YamlNode,
        ): LoadedUnit = LoadedUnit(
            resource = request.resource,
            scope = request.scope,
            role = request.role,
            profile = request.profile,
            layerAt = request.layerAt,
            outer = outer,
            stamp = stamp,
            document = document,
            content = content,
            storedVersion = null,
            isMigrated = false,
            isNewer = false,
            isWritable = !request.scope.isReadOnly && !context.storage.isReadOnly && request.resource.scheme == null,
        )
    }

    private fun profileOf(root: Resource, profile: String): Resource? {
        val base = root.path.removeSuffix(YAML)
        val prefix = root.scheme?.let { scheme -> scheme + SCHEME_SEPARATOR }.orEmpty()
        return Resource.parseOrNull(root.area, "$prefix$base.$profile$YAML")
    }

    private fun isGlob(location: String): Boolean = location.any { character -> character in GLOB_CHARACTERS }

    private fun problemOf(code: ViolationCode, message: String): ConfigDiagnostic =
        ConfigDiagnostic(pointer = JsonPointer.ROOT, code = code, severity = Severity.Error, message = message)

    private companion object {
        const val CYCLE: String = "An include closes a cycle"
        const val TOO_DEEP: String = "Includes nest deeper than the definition allows"
        const val TOO_MANY: String = "The configuration spans more resources than the definition allows"
        const val TOO_LARGE: String = "A resource is larger than the store reads"
        const val PLACEHOLDER: String = "placeholder"
    }
}
