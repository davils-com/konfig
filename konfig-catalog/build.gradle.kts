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
        description = "The catalog of configurations: exports the defaults, schemas and documentation of every " +
            "definition with an index and a lock of frozen versions, and decides whether a new version may ship."
    }
}

dependencies {
    commonMainApi(project(":konfig-core"))
    commonMainApi(libs.katalog.core)
    commonMainImplementation(libs.kotlinx.serialization.json)
}
