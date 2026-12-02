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

package com.davils.konfig.core.resolve

import com.davils.kaml.core.node.get
import com.davils.kaml.core.node.string
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kaml.document.pointer.at
import com.davils.konfig.core.ConfigSchemaKeywords
import com.davils.konfig.core.fixture.Database
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.Server
import com.davils.konfig.core.secret.Secret
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe

private const val DEFS: String = $$"$defs"
private const val SERVER_NAME: String = "com.davils.konfig.core.fixture.Server"
private const val PROPERTIES: String = "properties"
private const val DEFAULT: String = "default"

class SchemaDefaultsTest : FunSpec({
    context("the schema for defaults of the application") {
        test("equals the schema of the definition for the defaults of the model") {
            SERVER.schemaFor(Server()).toYaml() shouldBe SERVER.schema.toYaml()
        }

        test("takes the defaults of the application and redacts their secrets") {
            val defaults = Server(host = "handed", database = Database(password = Secret("hunter2")))

            val root = SERVER.schemaFor(defaults).toYaml()
            val server = root[DEFS][SERVER_NAME].shouldNotBeNull()

            server.at(JsonPointer.of(PROPERTIES, "host", DEFAULT)).string() shouldBe "handed"
            server.at(JsonPointer.of(PROPERTIES, "database", DEFAULT, "password")).string() shouldBe "****"
            server.at(JsonPointer.of(PROPERTIES, "tokens", ConfigSchemaKeywords.SECRET)).string() shouldBe "true"
        }

        test("leaves the defaults out when they cannot be written") {
            val root = SERVER.schemaFor(Server(host = "lone \uD800 surrogate")).toYaml()
            val server = root[DEFS][SERVER_NAME].shouldNotBeNull()

            server.at(JsonPointer.of(PROPERTIES, "host", DEFAULT)).shouldBeNull()
        }
    }

    context("the keywords of a configuration") {
        test("are named by stable constants") {
            ConfigSchemaKeywords.SECRET shouldBe "x-konfig-secret"
            ConfigSchemaKeywords.REQUIRES_RESTART shouldBe "x-konfig-requires-restart"
            ConfigSchemaKeywords.MERGE shouldBe "x-konfig-merge"
            ConfigSchemaKeywords.MERGE_APPEND shouldBe "append"
            ConfigSchemaKeywords.MERGE_BY_KEY shouldBe "by-key"
        }
    }
})
