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

package com.davils.konfig.testing.internal

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.document.ConfigDocument
import com.davils.konfig.core.document.ConfigDocuments
import com.davils.konfig.core.document.ConfigTexts
import com.davils.konfig.core.document.DocumentParsing
import com.davils.konfig.core.document.TextRendering
import com.davils.konfig.core.layer.ConfigLayer
import com.davils.konfig.core.layer.LayerRole
import com.davils.konfig.core.migration.Migration
import com.davils.konfig.core.migration.MigrationOutcome
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.core.policy.OnUnknown
import com.davils.konfig.core.resolve.ConfigResolver
import com.davils.konfig.core.resolve.Resolution
import com.davils.konfig.testing.migration.MigrationCheck
import com.davils.konfig.testing.migration.MigrationReport
import com.davils.konfig.testing.migration.MigrationSample

private val PROBED_POLICIES: Set<OnUnknown> = setOf(OnUnknown.Keep, OnUnknown.Warn)

internal class MigrationVerifier<T>(
    private val definition: ConfigDefinition<T>,
    private val resolver: ConfigResolver<T>,
    private val samples: List<MigrationSample>,
    private val unknownKey: String,
    private val isEveryVersionSampled: Boolean,
) {
    private val chain = definition.migrations
    private val current = definition.version
    private val versions: IntRange = chain.oldest..current
    private val failures: FailureCollector = FailureCollector()

    suspend fun verify(): MigrationReport {
        chained()
        covered()
        samples.forEach { sample -> SampleRun(sample).run() }
        return MigrationReport(
            id = definition.id,
            version = current,
            samples = samples.size,
            failures = failures.kept,
            omitted = failures.omitted,
        )
    }

    private fun chained() {
        val origins = chain.migrations.map(Migration::from).toSet()
        val missing = (chain.oldest until current).toSet() - origins
        missing.forEach { version ->
            failures.add(
                check = MigrationCheck.Chain,
                sample = null,
                version = version,
                pointer = JsonPointer.ROOT,
                message = "No migration leads up from version $version",
            )
        }
    }

    private fun covered() {
        if (!isEveryVersionSampled) return
        val sampled = samples.map(MigrationSample::version).toSet()
        versions.filterNot(sampled::contains).forEach { version ->
            failures.add(
                check = MigrationCheck.Coverage,
                sample = null,
                version = version,
                pointer = JsonPointer.ROOT,
                message = "No sample covers version $version",
            )
        }
    }

    private fun reachable(): List<Int> =
        (chain.oldest until current).filter { lower -> chain.canReach(from = current, to = lower) }

    private inner class SampleRun(private val sample: MigrationSample) {
        private val origin: ConfigOrigin.Document = ConfigOrigin.Document(sample.name, ConfigScope.User)

        suspend fun run() {
            val isKnown = sample.version in versions
            if (!isKnown) failedAtRoot(MigrationCheck.Coverage, sample.version, UNKNOWN)
            if (isKnown) known()
        }

        private suspend fun known() {
            val content = contentOf() ?: return
            val upgraded = up(MigrationCheck.Upgrade, content, sample.version) ?: return
            checked(content, upgraded)
        }

        private suspend fun checked(content: YamlNode, upgraded: YamlNode) {
            val isDecoded = decoded(MigrationCheck.Decoding, upgraded)
            idempotent(content, upgraded)
            composed(content, upgraded)
            roundTripped(upgraded)
            if (isDecoded && definition.policies.onUnknown in PROBED_POLICIES) probed(content)
        }

        private fun contentOf(): YamlNode? = when (val source = sample.source) {
            is SampleSource.Text -> parsed(source.text)
            is SampleSource.Node -> source.node
        }

        private fun parsed(text: String): YamlNode? {
            val document = when (val parsing = ConfigDocuments.parse(definition, origin, text)) {
                is DocumentParsing.Parsed -> parsing.document
                is DocumentParsing.Failed -> rejected(parsing.diagnostics, sample.version)
            } ?: return null
            val declared = document.version
            val isMismatched = declared != null && declared != sample.version
            val hasIncludes = document.includes.isNotEmpty()
            val problem = MISMATCHED.takeIf { isMismatched } ?: INCLUDING.takeIf { hasIncludes }
            problem?.let { message -> failedAtRoot(MigrationCheck.Parsing, sample.version, message) }
            return document.content.takeIf { problem == null }
        }

        private fun up(check: MigrationCheck, content: YamlNode, from: Int): YamlNode? =
            migrated(check = check, content = content, from = from, to = current)

        private fun down(check: MigrationCheck, upgraded: YamlNode, to: Int): YamlNode? =
            migrated(check = check, content = upgraded, from = current, to = to)

        private fun migrated(check: MigrationCheck, content: YamlNode, from: Int, to: Int): YamlNode? =
            when (val outcome = chain.migrate(content = content, from = from, to = to)) {
                is MigrationOutcome.Migrated -> {
                    outcome.content
                }

                is MigrationOutcome.Failed -> {
                    failed(check, from, outcome.diagnostic)
                    null
                }
            }

        private suspend fun decoded(check: MigrationCheck, upgraded: YamlNode): Boolean {
            val layer = ConfigLayer(origin = origin, role = LayerRole.Root, content = upgraded)
            val rejected = resolver.resolve(listOf(layer)) as? Resolution.Rejected ?: return true
            val errors = rejected.diagnostics.filter(ConfigDiagnostic::isError)
            errors.forEach { diagnostic -> failed(check, sample.version, diagnostic) }
            return false
        }

        private fun idempotent(content: YamlNode, upgraded: YamlNode) {
            val again = up(MigrationCheck.Idempotence, content, sample.version) ?: return
            differed(MigrationCheck.Idempotence, sample.version, Trees.Pair(expected = upgraded, actual = again))
            when (val rendering = ConfigTexts.rendering(definition = definition, document = null, content = upgraded)) {
                is TextRendering.Rendered -> reread(rendering.text, upgraded)
                is TextRendering.Refused -> failed(MigrationCheck.Idempotence, current, rendering.diagnostic)
            }
        }

        private fun reread(text: String, upgraded: YamlNode) {
            when (val parsing = ConfigDocuments.parse(definition, origin, text)) {
                is DocumentParsing.Parsed -> {
                    val reread = parsing.document.content
                    differed(MigrationCheck.Idempotence, current, Trees.Pair(expected = upgraded, actual = reread))
                }

                is DocumentParsing.Failed -> {
                    rejected(parsing.diagnostics, current)
                }
            }
        }

        private fun rejected(diagnostics: List<ConfigDiagnostic>, version: Int): ConfigDocument? {
            diagnostics.forEach { diagnostic -> failed(MigrationCheck.Parsing, version, diagnostic) }
            return null
        }

        private fun composed(content: YamlNode, upgraded: YamlNode) {
            for (middle in sample.version + 1 until current) {
                val between = migrated(
                    check = MigrationCheck.Composition,
                    content = content,
                    from = sample.version,
                    to = middle,
                )
                val onwards = between?.let { found -> up(MigrationCheck.Composition, found, middle) }
                val trees = onwards?.let { found -> Trees.Pair(expected = upgraded, actual = found) }
                trees?.let { found -> differed(MigrationCheck.Composition, middle, found) }
            }
        }

        private fun roundTripped(upgraded: YamlNode) {
            reachable().forEach { lower ->
                val lowered = down(MigrationCheck.RoundTrip, upgraded, lower)
                val raised = lowered?.let { found -> up(MigrationCheck.RoundTrip, found, lower) }
                val trees = raised?.let { found -> Trees.Pair(expected = upgraded, actual = found) }
                trees?.let { found -> differed(MigrationCheck.RoundTrip, lower, found) }
            }
        }

        private suspend fun probed(content: YamlNode) {
            val probed = Trees.probed(content, unknownKey)
            val upgraded = probed?.let { found -> up(MigrationCheck.UnknownKeys, found, sample.version) }
            val isKept = upgraded?.let { found -> Trees.isProbed(found, unknownKey) } != false
            if (!isKept) lost(sample.version, LOST)
            if (upgraded == null || !isKept) return
            decoded(MigrationCheck.UnknownKeys, upgraded)
            reachable().forEach { lower -> probedDown(upgraded, lower) }
        }

        private fun probedDown(upgraded: YamlNode, lower: Int) {
            val lowered = down(MigrationCheck.UnknownKeys, upgraded, lower)
            val raised = lowered?.let { found -> up(MigrationCheck.UnknownKeys, found, lower) }
            val isKept = listOfNotNull(lowered, raised).all { found -> Trees.isProbed(found, unknownKey) }
            if (!isKept) lost(lower, LOST_DOWN)
        }

        private fun lost(version: Int, message: String) {
            failures.add(
                check = MigrationCheck.UnknownKeys,
                sample = sample,
                version = version,
                pointer = JsonPointer.of(unknownKey),
                message = message,
            )
        }

        private fun differed(check: MigrationCheck, version: Int, trees: Trees.Pair) {
            val pointer = Trees.differenceOf(trees, definition.limits.yaml) ?: return
            val message = "${DIFFERENCES.getValue(check)} yields another tree than the upgrade of the sample"
            failures.add(check = check, sample = sample, version = version, pointer = pointer, message = message)
        }

        private fun failedAtRoot(check: MigrationCheck, version: Int, message: String) {
            failures.add(
                check = check,
                sample = sample,
                version = version,
                pointer = JsonPointer.ROOT,
                message = message,
            )
        }

        private fun failed(check: MigrationCheck, version: Int, diagnostic: ConfigDiagnostic) {
            failures.add(check = check, sample = sample, version = version, diagnostic = diagnostic)
        }
    }

    private companion object {
        const val MISMATCHED: String = "The text declares another version"
        const val INCLUDING: String = "The text includes other texts, which a sample cannot"
        const val UNKNOWN: String = "The definition reads no text of this version"
        const val LOST: String = "The upgrade lost an unknown key"
        const val LOST_DOWN: String = "Migrating down to this version and up lost an unknown key"

        val DIFFERENCES: Map<MigrationCheck, String> = mapOf(
            MigrationCheck.Idempotence to "Migrating the sample again or writing and reading its upgrade",
            MigrationCheck.Composition to "Migrating through this version",
            MigrationCheck.RoundTrip to "Migrating down to this version and up",
        )
    }
}
