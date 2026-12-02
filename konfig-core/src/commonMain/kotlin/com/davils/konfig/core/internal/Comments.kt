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

import com.davils.kaml.core.emit.YamlCommentsBuilder
import com.davils.kaml.core.emit.yamlComments
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.serialization.annotation.YamlComment
import com.davils.kore.core.failure.contained

internal object Comments {
    private val PROBE: YamlNode = yamlScalar("probe")

    fun linesOf(annotations: List<Annotation>): List<String> =
        annotations.filterIsInstance<YamlComment>().flatMap { comment -> comment.lines.asList() }

    fun areWritable(annotations: List<Annotation>): Boolean = linesOf(annotations).all(::isWritable)

    fun isWritable(line: String): Boolean = contained { yamlComments { comment(PROBE, line) } }.isSuccess

    fun add(builder: YamlCommentsBuilder, key: YamlNode, line: String) {
        if (isWritable(line)) builder.comment(key, line)
    }
}
