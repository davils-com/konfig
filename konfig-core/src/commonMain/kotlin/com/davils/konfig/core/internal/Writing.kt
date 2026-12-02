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

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.document.TextRendering
import com.davils.kore.core.failure.contained
import com.davils.kore.core.validation.violation.Severity

internal object Writing {
    val UNWRITABLE: ConfigDiagnostic = ConfigDiagnostic(
        pointer = JsonPointer.ROOT,
        code = ConfigurationViolationCodes.UNWRITABLE,
        severity = Severity.Error,
        message = "The configuration cannot be written as YAML",
    )

    fun rendering(render: () -> String): TextRendering {
        val text = contained(render).getOrNull() ?: return TextRendering.Refused(UNWRITABLE)
        return TextRendering.Rendered(text)
    }
}
