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

package com.davils.konfig.testing.migration

import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationLimits
import com.davils.konfig.core.document.ConfigDocuments
import com.davils.konfig.core.resolve.ConfigResolver
import com.davils.konfig.testing.TestingLimits
import com.davils.konfig.testing.TestingViolationCodes
import com.davils.konfig.testing.internal.MigrationVerifier
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

/**
 * The migration contract of a [definition]: the checks every definition with migrations passes before a release, so
 * that every text an older version wrote still opens, decodes and keeps its unknown keys, and a downgrade along
 * reversible migrations loses nothing. Built by [migrationContract].
 *
 * [verify] checks, for every sample, that it migrates up to the current version and decodes there, that migrating it
 * again, in steps through every version in between or after writing and reading the upgraded text yields the same
 * tree, that migrating the upgraded tree down to every version the chain reaches downwards and up again yields the
 * same tree, and that a key the model does not know survives all of this when the definition keeps or warns about
 * unknown keys. It also checks that the chain leads from its oldest version to the current one step by step and,
 * unless switched off, that every version has a sample.
 *
 * The work grows with the samples times the square of the versions; both are bounded by
 * [TestingLimits.MAX_SAMPLES] and [ConfigurationLimits.MAX_MIGRATION_STEPS].
 *
 * @param T the type of the model.
 * @property definition the definition.
 * @param samples the texts of older versions to check.
 * @param resolver the resolver that decodes an upgraded sample.
 * @property unknownKey the key added to every sample to check that unknown keys survive.
 * @property isEveryVersionSampled whether every version needs a sample.
 * @param isOverflowing whether more samples were declared than allowed.
 * @param unencodable how many samples could not be encoded.
 * @since 1.0.0
 */
public class MigrationContract<T> internal constructor(
    public val definition: ConfigDefinition<T>,
    samples: List<MigrationSample>,
    private val resolver: ConfigResolver<T>,
    public val unknownKey: String,
    public val isEveryVersionSampled: Boolean,
    private val isOverflowing: Boolean,
    private val unencodable: Int,
) : Validatable {
    /**
     * The samples, in the order they were declared.
     *
     * @since 1.0.0
     */
    public val samples: List<MigrationSample> = samples.immutableList()

    /**
     * Runs every check of the contract.
     *
     * @return the report of every failure; [MigrationReport.isPassed] if there is none.
     * @since 1.0.0
     */
    public suspend fun verify(): MigrationReport = MigrationVerifier(
        definition = definition,
        resolver = resolver,
        samples = samples,
        unknownKey = unknownKey,
        isEveryVersionSampled = isEveryVersionSampled,
    ).verify()

    override fun ValidationScope.validate() {
        if (isOverflowing) {
            fail(::samples, "may hold at most ${TestingLimits.MAX_SAMPLES} samples", TestingViolationCodes.TOO_MANY)
        }
        val names = samples.map(MigrationSample::name)
        if (names.distinct().size != names.size) {
            fail(::samples, "must name every sample once", TestingViolationCodes.DUPLICATE_SAMPLE)
        }
        if (!names.all(::isName)) {
            val message = "must have names of 1 to ${TestingLimits.MAX_SAMPLE_NAME_LENGTH} characters that are safe " +
                "to show"
            fail(::samples, message, TestingViolationCodes.INVALID_SAMPLE)
        }
        if (samples.any { sample -> sample.version !in 1..ConfigurationLimits.MAX_VERSION }) {
            fail(
                ::samples,
                "must have versions between 1 and ${ConfigurationLimits.MAX_VERSION}",
                TestingViolationCodes.INVALID_SAMPLE,
            )
        }
        if (unencodable > 0) {
            fail(::samples, "must hold values their serializers can encode", TestingViolationCodes.INVALID_SAMPLE)
        }
        validateUnknownKey()
    }

    private fun ValidationScope.validateUnknownKey() {
        val isValid = unknownKey.length in 1..TestingLimits.MAX_PROBE_LENGTH &&
            !unknownKey.startsWith(ConfigDocuments.VERSION_KEY.first()) &&
            SafeText.text(unknownKey) == unknownKey
        if (!isValid) {
            val message = "must have 1 to ${TestingLimits.MAX_PROBE_LENGTH} characters that are safe to show and " +
                "must not start with $"
            fail(::unknownKey, message, TestingViolationCodes.INVALID_PROBE)
        }
    }

    private fun isName(name: String): Boolean =
        name.length in 1..TestingLimits.MAX_SAMPLE_NAME_LENGTH && SafeText.text(name) == name

    /**
     * Returns the definition and the number of samples.
     *
     * @return the contract.
     * @since 1.0.0
     */
    override fun toString(): String = "MigrationContract(${definition.id}, samples=${samples.size})"
}
