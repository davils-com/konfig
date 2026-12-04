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

module com.davils.konfig.core {
    requires transitive kotlin.stdlib;
    requires transitive kotlinx.coroutines.core;
    requires transitive kotlinx.serialization.core;
    requires transitive kotlinx.serialization.json;
    requires transitive com.davils.kore.core;
    requires transitive com.davils.knot.environment;
    requires transitive com.davils.kaml.core;
    requires transitive com.davils.kaml.serialization;
    requires transitive com.davils.kaml.document;
    requires transitive com.davils.kaml.schema;

    exports com.davils.konfig.core;
    exports com.davils.konfig.core.annotation;
    exports com.davils.konfig.core.change;
    exports com.davils.konfig.core.compatibility;
    exports com.davils.konfig.core.diagnostic;
    exports com.davils.konfig.core.document;
    exports com.davils.konfig.core.layer;
    exports com.davils.konfig.core.migration;
    exports com.davils.konfig.core.origin;
    exports com.davils.konfig.core.plan;
    exports com.davils.konfig.core.policy;
    exports com.davils.konfig.core.resolve;
    exports com.davils.konfig.core.restart;
    exports com.davils.konfig.core.secret;
}
