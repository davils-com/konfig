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

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The codes of the violations of the builders of the test support.
 *
 * Every code is a stable name in the `konfig.testing` namespace.
 *
 * @since 1.0.0
 */
public object TestingViolationCodes {
    /**
     * A sample of a migration contract has an invalid name, version or text, or cannot be encoded.
     *
     * @since 1.0.0
     */
    public val INVALID_SAMPLE: ViolationCode = code("invalid-sample")

    /**
     * Two samples of a migration contract share a name.
     *
     * @since 1.0.0
     */
    public val DUPLICATE_SAMPLE: ViolationCode = code("duplicate-sample")

    /**
     * The unknown key a migration contract adds is empty, too long, reserved or unsafe to show.
     *
     * @since 1.0.0
     */
    public val INVALID_PROBE: ViolationCode = code("invalid-probe")

    /**
     * A fake secret resolver has an invalid scheme, locator, delay or lease.
     *
     * @since 1.0.0
     */
    public val INVALID_SECRET: ViolationCode = code("invalid-secret")

    /**
     * A fake secret resolver declares a locator twice.
     *
     * @since 1.0.0
     */
    public val DUPLICATE_SECRET: ViolationCode = code("duplicate-secret")

    /**
     * A fault of a faulty storage counts from below 1 or lasts no call, or a crash is due after a negative number of
     * mutations.
     *
     * @since 1.0.0
     */
    public val INVALID_FAULT: ViolationCode = code("invalid-fault")

    /**
     * A seed of a storage names a resource twice or names no valid resource.
     *
     * @since 1.0.0
     */
    public val INVALID_SEED: ViolationCode = code("invalid-seed")

    /**
     * A builder holds more declarations than its limit in [TestingLimits]; the excess was not kept.
     *
     * @since 1.0.0
     */
    public val TOO_MANY: ViolationCode = code("too-many")

    private fun code(name: String): ViolationCode = ViolationCode("konfig.testing.$name")
}
