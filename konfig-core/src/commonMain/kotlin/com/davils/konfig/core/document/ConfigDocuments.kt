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

package com.davils.konfig.core.document

import com.davils.kaml.core.YamlParseResult
import com.davils.kaml.core.diagnostic.YamlDiagnostic
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.boolean
import com.davils.kaml.core.node.get
import com.davils.kaml.core.node.int
import com.davils.kaml.core.node.isNull
import com.davils.kaml.core.node.string
import com.davils.kaml.core.syntax.YamlSyntaxTree
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.diagnostic.ConfigLocation
import com.davils.konfig.core.internal.NodePaths
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.kore.core.validation.violation.Severity
import com.davils.kore.core.validation.violation.ViolationCode

/**
 * Parses configuration texts.
 *
 * A configuration text is one YAML document holding a mapping. Two keys of its root are reserved: `$version`, the
 * version of the definition the text was written for, and `$include`, the texts it includes. A text is checked
 * against [ConfigDefinition.limits] before it is parsed, and no diagnostic of a text shows a part of it.
 *
 * @since 1.0.0
 */
public object ConfigDocuments {
    /**
     * The reserved key of the version of a text.
     *
     * @since 1.0.0
     */
    public const val VERSION_KEY: String = $$"$version"

    /**
     * The reserved key of the includes of a text.
     *
     * @since 1.0.0
     */
    public const val INCLUDE_KEY: String = $$"$include"

    private const val LIMIT_PREFIX: String = "kaml.limit."

    private const val PATH_KEY: String = "path"

    private const val OPTIONAL_KEY: String = "optional"

    private const val AT_KEY: String = "at"

    private const val TOO_LARGE: String = "The text exceeds a limit of its configuration"

    private val RESERVED: Set<String> = setOf(VERSION_KEY, INCLUDE_KEY)

    /**
     * Parses [text] of [origin] as a text of [definition].
     *
     * @param definition the configuration the text belongs to.
     * @param origin the text.
     * @param text the text as the store read it.
     * @return the document, or the diagnostics of a text that is too large, malformed, no mapping or holds a
     * malformed `$version` or `$include`.
     * @since 1.0.0
     */
    public fun parse(definition: ConfigDefinition<*>, origin: ConfigOrigin.Document, text: String): DocumentParsing {
        if (text.length > definition.limits.maxTextLength) {
            val diagnostic = diagnostic(ConfigurationViolationCodes.TOO_LARGE, TOO_LARGE, location = null)
            return DocumentParsing.Failed(listOf(diagnostic))
        }
        return parsed(Reading(definition, origin, YamlSyntaxTree.parse(text, definition.yaml)))
    }

    private fun parsed(reading: Reading): DocumentParsing {
        val errors = reading.tree.diagnostics.filter(::isError)
        if (errors.isNotEmpty()) return reading.failed(errors)
        return when (val composed = reading.tree.compose()) {
            is YamlParseResult.Parsed -> mappingOf(reading, rootOf(composed))
            is YamlParseResult.Failed -> reading.failed(composed.diagnostics.filter(::isError))
        }
    }

    private fun rootOf(composed: YamlParseResult.Parsed): YamlNode {
        val root = composed.stream.documents
            .firstOrNull()
            ?.root
        return root.takeUnless { node -> node.isNull } ?: NodePaths.EMPTY
    }

    private fun isError(diagnostic: YamlDiagnostic): Boolean = diagnostic.severity == Severity.Error

    private fun mappingOf(reading: Reading, root: YamlNode): DocumentParsing {
        val mapping = root as? YamlNode.Mapping
            ?: return reading.refused(ConfigurationViolationCodes.NOT_A_MAPPING, "A configuration text holds a mapping")
        return versioned(reading, mapping)
    }

    private fun versioned(reading: Reading, mapping: YamlNode.Mapping): DocumentParsing {
        val versionNode = mapping[VERSION_KEY]
        val version = versionNode.int()?.takeIf { found -> found in 1..ConfigurationLimits.MAX_VERSION }
        if (versionNode != null && version == null) {
            return reading.refused(ConfigurationViolationCodes.VERSION, "The version is no positive whole number")
        }
        return included(reading, mapping, version)
    }

    private fun included(reading: Reading, mapping: YamlNode.Mapping, version: Int?): DocumentParsing {
        val limit = reading.definition.limits.maxIncludes
        val includes = includesOf(mapping[INCLUDE_KEY])?.takeIf { found -> found.size <= limit }
            ?: return reading.refused(
                ConfigurationViolationCodes.INCLUDE,
                "An include names a path or a mapping of path, optional and at, and a text has at most $limit",
            )
        val content = NodePaths.rebuilt(
            mapping,
            mapping.entries.filter { entry -> NodePaths.keyOf(entry) !in RESERVED },
        )
        val stored = version ?: reading.definition.unversioned
        val document = ConfigDocument(
            origin = reading.origin,
            tree = reading.tree,
            node = mapping,
            version = version,
            storedVersion = stored,
            isNewer = stored > reading.definition.version,
            includes = includes,
            content = content,
        )
        return DocumentParsing.Parsed(document)
    }

    private fun includesOf(node: YamlNode?): List<ConfigInclude>? {
        val sequence = node as? YamlNode.Sequence ?: return emptyList<ConfigInclude>().takeIf { node == null }
        val items = sequence.items
        val includes = items.mapNotNull(::includeOf)
        return includes.takeIf { includes.size == items.size }
    }

    private fun includeOf(item: YamlNode): ConfigInclude? = when (item) {
        is YamlNode.Scalar -> {
            item.string()?.let { location ->
                ConfigInclude(
                    location = location,
                    isOptional = false,
                    at = JsonPointer.ROOT,
                )
            }
        }

        is YamlNode.Mapping -> {
            mappedInclude(item)
        }

        is YamlNode.Sequence -> {
            null
        }
    }

    private fun mappedInclude(mapping: YamlNode.Mapping): ConfigInclude? {
        val location = mapping[PATH_KEY].string()
        val atNode = mapping[AT_KEY]
        val at = atNode.string()?.let(JsonPointer::parseOrNull) ?: JsonPointer.ROOT.takeIf { atNode == null }
        val optionalNode = mapping[OPTIONAL_KEY]
        val isOptional = optionalNode.boolean() ?: false.takeIf { optionalNode == null }
        if (location == null || at == null || isOptional == null) return null
        return ConfigInclude(location = location, isOptional = isOptional, at = at)
    }

    private fun diagnostic(code: ViolationCode, message: String, location: ConfigLocation?): ConfigDiagnostic =
        ConfigDiagnostic(
            pointer = JsonPointer.ROOT,
            code = code,
            severity = Severity.Error,
            message = message,
            location = location,
        )

    private class Reading(
        val definition: ConfigDefinition<*>,
        val origin: ConfigOrigin.Document,
        val tree: YamlSyntaxTree,
    ) {
        fun problemOf(failure: YamlDiagnostic): ConfigDiagnostic {
            val isLimit = failure.code.value.startsWith(LIMIT_PREFIX)
            val code = ConfigurationViolationCodes.TOO_LARGE.takeIf { isLimit } ?: ConfigurationViolationCodes.SYNTAX
            val message = TOO_LARGE.takeIf { isLimit } ?: "The text is no valid YAML"
            return diagnostic(code, message, Locations.at(origin, tree, failure.range.start))
        }

        fun failed(failures: List<YamlDiagnostic>): DocumentParsing.Failed =
            DocumentParsing.Failed(failures.map(::problemOf))

        fun refused(code: ViolationCode, message: String): DocumentParsing.Failed =
            DocumentParsing.Failed(listOf(diagnostic(code, message, Locations.at(origin, tree, 0))))
    }
}
