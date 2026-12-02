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

package com.davils.konfig.testing

/**
 * The limits of the test support of the configuration.
 *
 * A declaration beyond a limit is not kept but reported once by the builder that refuses it.
 *
 * @since 1.0.0
 */
public object TestingLimits {
    /**
     * The most samples a migration contract holds.
     *
     * @since 1.0.0
     */
    public const val MAX_SAMPLES: Int = 256

    /**
     * The longest name of a sample of a migration contract.
     *
     * @since 1.0.0
     */
    public const val MAX_SAMPLE_NAME_LENGTH: Int = 64

    /**
     * The longest key of the unknown key a migration contract adds to every sample.
     *
     * @since 1.0.0
     */
    public const val MAX_PROBE_LENGTH: Int = 64

    /**
     * The most failures a report keeps; it counts the others.
     *
     * @since 1.0.0
     */
    public const val MAX_FAILURES: Int = 1_000

    /**
     * The most failures the message of a [ContractViolation] lists; it counts the others.
     *
     * @since 1.0.0
     */
    public const val MAX_SHOWN_FAILURES: Int = 50

    /**
     * The most locators a fake secret resolver declares.
     *
     * @since 1.0.0
     */
    public const val MAX_FAKE_SECRETS: Int = 1_024

    /**
     * The most requests a fake secret resolver records; it counts the others.
     *
     * @since 1.0.0
     */
    public const val MAX_RECORDED_REQUESTS: Int = 4_096

    /**
     * The most faults a faulty storage declares.
     *
     * @since 1.0.0
     */
    public const val MAX_FAULTS: Int = 64

    /**
     * The most resources a seed of a storage holds.
     *
     * @since 1.0.0
     */
    public const val MAX_SEEDED_RESOURCES: Int = 4_096

    /**
     * The most entries a key-value store in memory holds.
     *
     * @since 1.0.0
     */
    public const val MAX_MEMORY_ENTRIES: Int = 1_048_576
}
