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

package com.davils.konfig.core.internal

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.layer.ConfigOrigins
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.policy.OnPlaintextSecret
import com.davils.konfig.core.secret.SecretReference
import com.davils.konfig.core.secret.SecretResolution
import com.davils.konfig.core.secret.SecretResolver
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.validation.violation.Severity
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

private val PLAINTEXT_SEVERITIES: Map<OnPlaintextSecret, Severity> = mapOf(
    OnPlaintextSecret.Warn to Severity.Warning,
    OnPlaintextSecret.Refuse to Severity.Error,
)

internal class SecretPass(
    private val definition: ConfigDefinition<*>,
    private val resolvers: Map<String, SecretResolver>,
    private val timeout: Duration,
) {
    suspend fun resolved(origins: ConfigOrigins, secrets: List<SecretText>): SecretOutcome {
        val findings = Findings(definition, origins)
        val outcome = SecretOutcome(origins.node)
        val (remote, local) = secrets.partition { secret -> origins.originOf(secret.pointer) is ConfigOrigin.Remote }
        remote.forEach { secret ->
            outcome.diagnostics += findings.of(
                pointer = secret.pointer,
                code = ConfigurationViolationCodes.REMOTE_SECRET,
                severity = Severity.Error,
                message = REMOTE_MESSAGE,
            )
        }
        val parsed = local.map { secret -> secret.pointer to SecretReference.parseOrNull(secret.text) }
        parsed.filter { (_, reference) -> reference == null }.forEach { (pointer, _) ->
            plaintext(outcome = outcome, findings = findings, pointer = pointer, origin = origins.originOf(pointer))
        }
        val references = parsed.mapNotNull { (pointer, reference) -> reference?.let { found -> pointer to found } }
        val (trusted, untrusted) = references.partition { (pointer, _) ->
            origins.originOf(pointer) is ConfigOrigin.Document
        }
        untrusted.forEach { (pointer, _) ->
            outcome.diagnostics += findings.of(
                pointer = pointer,
                code = ConfigurationViolationCodes.UNTRUSTED_REFERENCE,
                severity = Severity.Error,
                message = UNTRUSTED_MESSAGE,
            )
        }
        trusted.take(ConfigurationLimits.MAX_SECRET_REFERENCES).forEach { (pointer, reference) ->
            resolve(outcome = outcome, findings = findings, pointer = pointer, reference = reference)
        }
        val excess = trusted.size - ConfigurationLimits.MAX_SECRET_REFERENCES
        if (excess > 0) {
            val message = "$excess secret references beyond the limit of " +
                "${ConfigurationLimits.MAX_SECRET_REFERENCES} are not resolved"
            outcome.diagnostics += findings.of(
                pointer = JsonPointer.ROOT,
                code = ConfigurationViolationCodes.TOO_MANY,
                severity = Severity.Error,
                message = message,
            )
        }
        return outcome
    }

    private fun plaintext(outcome: SecretOutcome, findings: Findings, pointer: JsonPointer, origin: ConfigOrigin) {
        val document = origin as? ConfigOrigin.Document ?: return
        outcome.plaintext += document
        val severity = PLAINTEXT_SEVERITIES[definition.policies.onPlaintextSecret] ?: return
        outcome.diagnostics += findings.of(
            pointer = pointer,
            code = ConfigurationViolationCodes.PLAINTEXT_SECRET,
            severity = severity,
            message = PLAINTEXT,
        )
    }

    private suspend fun resolve(
        outcome: SecretOutcome,
        findings: Findings,
        pointer: JsonPointer,
        reference: SecretReference,
    ) {
        val resolver = resolvers[reference.scheme]
        val answer = resolver?.let { found ->
            attempted { withTimeoutOrNull(timeout) { found.resolve(reference.locator) } }.getOrNull()
        }
        val resolved = answer as? SecretResolution.Resolved
        if (resolved == null) {
            val message = "The secret reference of the scheme ${reference.scheme} cannot be resolved"
            outcome.diagnostics += findings.of(
                pointer = pointer,
                code = ConfigurationViolationCodes.UNRESOLVED_REFERENCE,
                severity = Severity.Error,
                message = message,
            )
            return
        }
        outcome.reveal(pointer, resolved)
    }

    internal class SecretOutcome(node: YamlNode) {
        var node: YamlNode = node
            private set

        val diagnostics: MutableList<ConfigDiagnostic> = mutableListOf()

        val leases: MutableMap<JsonPointer, Duration> = linkedMapOf()

        val plaintext: MutableSet<ConfigOrigin.Document> = linkedSetOf()

        fun reveal(pointer: JsonPointer, resolved: SecretResolution.Resolved) {
            node = NodePaths.with(node, pointer, yamlScalar(resolved.secret.reveal()))
            resolved.lease?.let { lease -> leases[pointer] = lease }
        }
    }

    private companion object {
        const val UNTRUSTED_MESSAGE: String = "A secret reference is only trusted in a configuration text"

        const val REMOTE_MESSAGE: String = "A secret is never set by a merge patch of a control plane"

        const val PLAINTEXT: String = $$"The secret is stored in plain text; store a reference such as ${env:NAME}"
    }
}
