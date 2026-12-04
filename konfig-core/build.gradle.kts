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

plugins {
    id("konfig.serialization-library")
}

kreate {
    project {
        description = "The configuration of a Davils application without any storage: typed definitions, " +
            "migrations, layers, overrides from the environment, secrets, validation and compatibility."
    }
}

dependencies {
    commonMainApi(libs.kore.core)
    commonMainApi(libs.knot.environment)
    commonMainApi(libs.kotlinx.coroutines.core)
    commonMainApi(libs.kotlinx.serialization.core)
    commonMainApi(libs.kotlinx.serialization.json)
    commonMainApi(libs.kaml.core)
    commonMainApi(libs.kaml.serialization)
    commonMainApi(libs.kaml.document)
    commonMainApi(libs.kaml.schema)
}
