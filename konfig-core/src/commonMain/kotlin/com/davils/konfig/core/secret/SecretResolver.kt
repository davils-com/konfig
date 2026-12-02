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

package com.davils.konfig.core.secret

/**
 * Resolves the [SecretReference]s of one [scheme], such as `env` for the environment or `file` for files a store
 * reads.
 *
 * A resolution calls [resolve] inside a timeout and contains what it throws: a failure, a timeout or an exception
 * becomes an unresolved reference, reported without its locator or any value. An implementation bounds what it
 * reads before it reads it and never logs a value.
 *
 * @since 1.0.0
 */
public interface SecretResolver {
    /**
     * The lower-case kebab scheme this resolver handles, such as `env`.
     *
     * @since 1.0.0
     */
    public val scheme: String

    /**
     * Looks up the secret at [locator].
     *
     * @param locator the locator of the reference, such as the name of a variable.
     * @return the secret, [SecretResolution.Missing] if nothing is stored there, or [SecretResolution.Failed].
     * @since 1.0.0
     */
    public suspend fun resolve(locator: String): SecretResolution
}
