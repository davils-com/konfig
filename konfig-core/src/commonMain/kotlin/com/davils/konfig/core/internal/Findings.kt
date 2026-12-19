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

package com.davils.konfig.core.internal

import com.davils.kaml.core.diagnostic.YamlDiagnostic
import com.davils.kaml.core.diagnostic.YamlDiagnosticCode
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.layer.ConfigOrigins
import com.davils.konfig.core.policy.OnUnknown
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.violation.Severity
import com.davils.kore.core.validation.violation.Violation
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kore.core.validation.violation.ViolationPath

private val UNKNOWN_SEVERITIES: Map<OnUnknown, Severity> = mapOf(
    OnUnknown.Warn to Severity.Warning,
    OnUnknown.Drop to Severity.Warning,
    OnUnknown.Fail to Severity.Error,
)

private val DECODE_CODES: Map<YamlDiagnosticCode, ViolationCode> = mapOf(
    YamlDiagnosticCode.TypeMismatch to ConfigurationViolationCodes.TYPE,
    YamlDiagnosticCode.MissingPolymorphicType to ConfigurationViolationCodes.TYPE,
    YamlDiagnosticCode.UnknownPolymorphicType to ConfigurationViolationCodes.TYPE,
    YamlDiagnosticCode.MissingProperty to ConfigurationViolationCodes.MISSING,
    YamlDiagnosticCode.TooDeep to ConfigurationViolationCodes.TOO_LARGE,
    YamlDiagnosticCode.TooManyNodes to ConfigurationViolationCodes.TOO_LARGE,
)

private val MESSAGES: Map<ViolationCode, String> = mapOf(
    ConfigurationViolationCodes.TYPE to "The value has another type than the configuration expects",
    ConfigurationViolationCodes.MISSING to "A required value is missing",
    ConfigurationViolationCodes.INVALID to "The value is not allowed",
    ConfigurationViolationCodes.TOO_LARGE to "The value exceeds the limits of the configuration",
)

internal class Findings(private val definition: ConfigDefinition<*>, private val origins: ConfigOrigins) {
    fun unknown(keys: List<UnknownKey>): List<ConfigDiagnostic> {
        val (enforced, other) = keys.partition { key -> origins.isEnforcedWithin(key.pointer) }
        val severity = UNKNOWN_SEVERITIES[definition.policies.onUnknown]
        val found = severity?.let { shown -> unknown(other, shown) }.orEmpty()
        return unknown(enforced, Severity.Error) + found
    }

    private fun unknown(keys: List<UnknownKey>, severity: Severity): List<ConfigDiagnostic> {
        val diagnostics = keys.map { (pointer, suggestions) ->
            val names = suggestions.joinToString(separator = ", ") { name -> SafeText.quoted(name) }
            val hint = "; did you mean $names?".takeIf { suggestions.isNotEmpty() }.orEmpty()
            of(
                pointer = pointer,
                code = ConfigurationViolationCodes.UNKNOWN,
                severity = severity,
                message = "The key is not part of the configuration$hint",
            )
        }
        return bounded(diagnostics, ConfigurationViolationCodes.UNKNOWN, severity)
    }

    fun decoding(walked: Walked, problems: List<YamlDiagnostic>): List<ConfigDiagnostic> {
        val places = walked.visits.flatMap { visit ->
            val keys = NodePaths.entriesOf(visit.node).map { entry ->
                visit.pointer.child(NodePaths.textAt(entry.key, JsonPointer.ROOT)) to entry.key.range
            }
            listOf(visit.pointer to visit.node.range) + keys
        }
        val diagnostics = problems.map { problem ->
            val matching = places.filter { [_, range] -> range == problem.range }
            val pointer = matching.map { [pointer, _] -> pointer }.lastOrNull() ?: JsonPointer.ROOT
            val code = DECODE_CODES[problem.code] ?: ConfigurationViolationCodes.INVALID
            of(
                pointer = pointer,
                code = code,
                severity = Severity.Error,
                message = MESSAGES.getValue(code),
            )
        }
        return bounded(diagnostics, ConfigurationViolationCodes.INVALID, Severity.Error)
    }

    fun violations(violations: List<Violation>): List<ConfigDiagnostic> {
        val diagnostics = violations.map { violation ->
            of(
                pointer = pointerOf(violation.path),
                code = violation.code,
                severity = violation.severity,
                message = violation.message,
            )
        }
        return bounded(diagnostics, ConfigurationViolationCodes.INVALID, Severity.Error)
    }

    fun located(diagnostics: List<ConfigDiagnostic>): List<ConfigDiagnostic> = diagnostics.map { diagnostic ->
        of(
            pointer = diagnostic.pointer,
            code = diagnostic.code,
            severity = diagnostic.severity,
            message = diagnostic.message,
        )
    }

    fun of(pointer: JsonPointer, code: ViolationCode, severity: Severity, message: String): ConfigDiagnostic =
        ConfigDiagnostic(
            pointer = pointer,
            code = code,
            severity = severity,
            message = message,
            location = origins.locationOf(pointer),
        )

    private fun bounded(
        diagnostics: List<ConfigDiagnostic>,
        code: ViolationCode,
        severity: Severity,
    ): List<ConfigDiagnostic> {
        val limit = ConfigurationLimits.MAX_DIAGNOSTICS
        val rest = diagnostics.size - limit
        val summary = ConfigDiagnostic(
            pointer = JsonPointer.ROOT,
            code = code,
            severity = severity,
            message = "$rest further findings of this kind are not reported",
        )
        return diagnostics.take(limit) + listOf(summary).filter { rest > 0 }
    }

    private fun pointerOf(path: ViolationPath): JsonPointer = JsonPointer.of(
        path.segments.map { segment ->
            when (segment) {
                is ViolationPath.Segment.Name -> segment.value
                is ViolationPath.Segment.Index -> segment.value.toString()
                is ViolationPath.Segment.Key -> segment.value
            }
        },
    )
}
