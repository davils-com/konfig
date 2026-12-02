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

package com.davils.konfig.testing.secret

/**
 * Creates a fake [com.davils.konfig.core.secret.SecretResolver] of [scheme] that answers what [block]
 * declares, for tests of definitions, resolvers and stores with secret references.
 *
 * ```
 * val vault = fakeSecretResolver("vault") {
 *     secret("db", "s3cret")
 *     missing("gone")
 *     failing("broken")
 *     slow("remote", delay = 1.minutes)
 * }
 * ```
 *
 * @param scheme the lower-case kebab scheme, such as `vault`.
 * @param block declares the answers.
 * @return the resolver.
 * @throws com.davils.kore.core.validation.report.ValidationException if the scheme, a locator, a delay or a lease
 * is invalid, a locator is declared twice or more than [com.davils.konfig.testing.TestingLimits.MAX_FAKE_SECRETS]
 * locators are declared.
 * @since 1.0.0
 */
public fun fakeSecretResolver(scheme: String, block: FakeSecretResolverBuilder.() -> Unit = {}): FakeSecretResolver {
    val builder = FakeSecretResolverBuilder(scheme)
    builder.block()
    return builder.build()
}
