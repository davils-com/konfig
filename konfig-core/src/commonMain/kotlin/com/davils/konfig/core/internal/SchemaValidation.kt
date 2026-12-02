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

package com.davils.konfig.core.internal

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kaml.schema.JsonSchema
import com.davils.kaml.schema.JsonSchemaError
import com.davils.kaml.schema.JsonSchemaErrorCode
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.kore.core.validation.violation.Severity
import com.davils.kore.core.validation.violation.ViolationCode

private val CODES: Map<JsonSchemaErrorCode, ViolationCode> = mapOf(
    JsonSchemaErrorCode.Type to ConfigurationViolationCodes.TYPE,
    JsonSchemaErrorCode.AnyOf to ConfigurationViolationCodes.TYPE,
    JsonSchemaErrorCode.OneOf to ConfigurationViolationCodes.TYPE,
    JsonSchemaErrorCode.Required to ConfigurationViolationCodes.MISSING,
)

internal class SchemaValidation(private val schema: JsonSchema, private val walk: ShapeWalk) : SchemaCheck {
    override fun check(node: YamlNode): List<ConfigDiagnostic> {
        val result = schema.validate(node)
        val diagnostics = result.errors.map { error -> diagnosticOf(error, node) }.distinct()
        val truncated = ConfigDiagnostic(
            pointer = JsonPointer.ROOT,
            code = ConfigurationViolationCodes.INVALID,
            severity = Severity.Error,
            message = "Further findings of the schema are not reported",
        )
        return diagnostics + listOf(truncated).filter { result.isTruncated }
    }

    private fun diagnosticOf(error: JsonSchemaError, node: YamlNode): ConfigDiagnostic {
        val pointer = error.instanceLocation
        val isSecret = walk.navigate(pointer, node)?.isSecret == true
        val code = ConfigurationViolationCodes.UNDECIDED.takeIf { error.code.isUndecided }
            ?: CODES[error.code]
            ?: ConfigurationViolationCodes.INVALID
        val shown = "The secret does not satisfy the keyword ${error.code.keyword} of the schema"
        return ConfigDiagnostic(
            pointer = pointer,
            code = code,
            severity = Severity.Error,
            message = shown.takeIf { isSecret } ?: "The value ${error.message}",
        )
    }
}
