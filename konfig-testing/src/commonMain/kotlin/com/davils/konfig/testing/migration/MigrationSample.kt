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

import com.davils.konfig.testing.internal.SampleSource
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText

/**
 * A sample of a migration contract: a text or an encoded value of one version of a definition, declared by
 * [MigrationContractBuilder.text] or [MigrationContractBuilder.value].
 *
 * Its `toString` shows the name and the version, never the text.
 *
 * @since 1.0.0
 */
public class MigrationSample internal constructor(name: String, version: Int, internal val source: SampleSource) {
    /**
     * The name of the sample, unique in its contract.
     *
     * @since 1.0.0
     */
    @Suppress("CanBePrimaryConstructorProperty")
    public val name: String = name

    /**
     * The version the sample has.
     *
     * @since 1.0.0
     */
    @Suppress("CanBePrimaryConstructorProperty")
    public val version: Int = version

    /**
     * Whether the sample is an encoded value rather than a text.
     *
     * @since 1.0.0
     */
    public val isTyped: Boolean get() = source !is SampleSource.Text

    /**
     * Returns the name and the version of the sample, the name escaped.
     *
     * @return the sample.
     * @since 1.0.0
     */
    override fun toString(): String = "MigrationSample(${SafeText.quoted(name)}, version=$version)"
}
