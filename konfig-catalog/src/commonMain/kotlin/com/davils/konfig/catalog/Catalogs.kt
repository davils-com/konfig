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

package com.davils.konfig.catalog

/**
 * Declares the catalog of the configurations of [application].
 *
 * ```kotlin
 * val catalog = catalog("inventory") {
 *     entry(server)
 *     entry(plugins, location = "plugins/settings.yaml", owner = "com.example.plugins")
 *     retire("legacy")
 * }
 * val plan = catalog.plan(fileSystem.previousCatalog(catalog, directory).getOrThrow())
 * plan.write(fileSystem.catalogTarget(directory))
 * ```
 *
 * @param application the lower-case kebab name of the application, such as `inventory`, of at most
 * [CatalogLimits.MAX_APPLICATION_LENGTH] characters.
 * @param block declares the entries and the retired ids.
 * @return the validated catalog.
 * @throws com.davils.kore.core.validation.report.ValidationException if the declaration breaks a rule; the report
 * lists every problem with a code of [CatalogViolationCodes] and never shows a refused name.
 * @since 1.0.0
 */
public fun catalog(application: String, block: CatalogBuilder.() -> Unit): ConfigCatalog {
    val builder = CatalogBuilder(application)
    builder.block()
    return builder.build()
}
