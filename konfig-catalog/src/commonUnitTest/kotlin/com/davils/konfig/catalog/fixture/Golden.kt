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

package com.davils.konfig.catalog.fixture

internal fun lines(vararg lines: String): String = lines.joinToString(separator = "") { line -> line + "\n" }

internal val GOLDEN_DEFAULTS: String = lines(
    $$"""# yaml-language-server: $schema=./gateway.schema.json""",
    $$"""$version: 1""",
    "# The name the gateway answers to",
    "host: localhost",
    "port: 8080",
    """password: "****"""",
    "tags: []",
    "mode: Fast",
    "timeout: null",
    "ratio: 0.5",
    "upstream:",
    "  url: https://example.org",
    "  retries: 3",
)

internal val GOLDEN_DOCUMENTATION: String = lines(
    "# gateway",
    "",
    "- Version: 1",
    "- Owner: inventory",
    """- Location: gateway\.yaml""",
    """- Defaults: gateway\.yaml""",
    """- Schema: gateway\.schema\.json""",
    "",
    "## Properties",
    "",
    "| Property | Type | Default | Flags | Description |",
    "| --- | --- | --- | --- | --- |",
    """| host | string | \"localhost\" |  | The name the gateway answers to |""",
    "| port | integer | 8080 | restart |  |",
    """| password | string | \*\*\*\* | secret |  |""",
    """| tags | array of string | \[\] |  |  |""",
    """| mode | one of \"Fast\"\, \"Safe\" | \"Fast\" |  |  |""",
    "| timeout | integer or null | null |  |  |",
    """| ratio | number | 0\.5 |  |  |""",
    """| upstream | Upstream | \{\"retries\"\:3\,\"url\"\:\"https\:\/\/example\.org\"\} |  |  |""",
    "",
    "## Upstream",
    "",
    "| Property | Type | Default | Flags | Description |",
    "| --- | --- | --- | --- | --- |",
    "| url | string |  |  |  |",
    "| retries | integer |  |  |  |",
)

internal val GOLDEN_INDEX: String = lines(
    "{",
    """    "format": 1,""",
    """    "application": "inventory",""",
    """    "entries": [""",
    "        {",
    """            "id": "gateway",""",
    """            "version": 1,""",
    """            "owner": "inventory",""",
    """            "location": "gateway.yaml",""",
    """            "defaults": "gateway/v1/gateway.yaml",""",
    """            "schema": "gateway/v1/gateway.schema.json",""",
    """            "documentation": "gateway/v1/gateway.md"""",
    "        }",
    "    ],",
    """    "retired": []""",
    "}",
)

internal val GOLDEN_LOCK: String = lines(
    "# The frozen versions of the configuration catalog: the SHA-256 of the normalized schema of every exported " +
        $$"""version, without description, title, examples, $comment and deprecated.""",
    "# Each line reads <id> <version> <sha256>. A released version never changes; never edit this file.",
    "format 1",
    "gateway 1 $GOLDEN_SCHEMA_NORMALIZED_SHA256",
)

internal const val GOLDEN_SCHEMA_NORMALIZED_SHA256: String =
    "dc764757d25246ba225355d4b13ffa576322c6a0162bc82fe87b3c638609af0c"

internal const val GOLDEN_SCHEMA_SHA256: String = "0df00678a55baa6addd8c41cc91cc394066bc1726adaa48c8b0738f4c084a5a0"

internal const val GOLDEN_SCHEMA_COMPACT: String =
    $$"""{"$defs":{"Gateway":{"properties":{"host":{"default":"localhost","desc""" +
        """ription":"The name the gateway answers to","type":"string"},"mode":{"d""" +
        """efault":"Fast","enum":["Fast","Safe"]},"password":{"default":"****","t""" +
        """ype":"string","x-konfig-secret":true},"port":{"default":8080,"maximum":2""" +
        """147483647,"minimum":-2147483648,"type":"integer","x-konfig-requires-rest""" +
        """art":true},"ratio":{"default":0.5,"type":"number"},"tags":{"default":[""" +
        """],"items":{"type":"string"},"type":"array"},"timeout":{"anyOf":[{"maxi""" +
        """mum":9223372036854775807,"minimum":-9223372036854775808,"type":"intege""" +
        $$"""r"},{"type":"null"}],"default":null},"upstream":{"$ref":"#/$defs/Upstr""" +
        """eam","default":{"retries":3,"url":"https://example.org"}}},"type":"obj""" +
        """ect"},"Upstream":{"properties":{"retries":{"maximum":2147483647,"minim""" +
        """um":-2147483648,"type":"integer"},"url":{"type":"string"}},"type":"obj""" +
        $$"""ect"}},"$ref":"#/$defs/Gateway","$schema":"https://json-schema.org/dra""" +
        """ft/2020-12/schema"}"""
