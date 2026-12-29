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

import com.davils.kaml.document.merge.YamlSequenceMerge
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.annotation.MergeAppend
import com.davils.konfig.core.annotation.MergeByKey
import kotlinx.serialization.descriptors.SerialDescriptor

private const val ANY: String = "*"

internal class ShapeCatalog(root: SerialDescriptor) {
    val required: List<JsonPointer> = requiredOf(root)

    val sequenceMerges: Map<String, YamlSequenceMerge>
        field = linkedMapOf<String, YamlSequenceMerge>()

    val collisions: List<JsonPointer>
        field = mutableListOf<JsonPointer>()

    val unsafeComments: List<JsonPointer>
        field = mutableListOf<JsonPointer>()

    var hasSecrets: Boolean = false
        private set

    init {
        visit(Step(descriptor = root, tokens = emptyList(), visited = emptySet(), isMapFree = true, isReachable = true))
    }

    private fun visit(step: Step) {
        val descriptor = step.descriptor
        when (Shapes.kindOf(descriptor)) {
            Shapes.Kind.Record -> {
                record(step, Shapes.unwrapped(descriptor))
            }

            Shapes.Kind.Sealed -> {
                Shapes.subclassesOf(descriptor).forEach { subclass ->
                    record(step.copy(isReachable = false), subclass)
                }
            }

            Shapes.Kind.Items -> {
                visit(childOf(step, Shapes.itemOf(descriptor), ANY))
            }

            Shapes.Kind.Entries -> {
                visit(childOf(step, Shapes.valueOf(descriptor), ANY).copy(isMapFree = false))
            }

            Shapes.Kind.Leaf -> {
                hasSecrets = hasSecrets || Shapes.isSecret(descriptor)
            }

            Shapes.Kind.Opaque -> {
                hasSecrets = true
            }
        }
    }

    private fun record(step: Step, record: SerialDescriptor) {
        if (record.serialName in step.visited) return
        val inside = step.copy(visited = step.visited + record.serialName)
        val names = (0 until record.elementsCount).map(record::getElementName)
        val words = names.map(Words::wordOf)
        names.forEachIndexed { index, name ->
            val child = childOf(inside, record.getElementDescriptor(index), name)
            remember(child, record.getElementAnnotations(index))
            val isWritable = Comments.areWritable(record.getElementAnnotations(index))
            if (!isWritable) unsafeComments += JsonPointer.of(child.tokens)
            val word = words[index]
            val isClash = !Words.isValidWord(word) || words.count { other -> other == word } > 1
            if (isClash && step.isReachable) collisions += JsonPointer.of(child.tokens)
            visit(child)
        }
    }

    private fun remember(step: Step, annotations: List<Annotation>) {
        if (!step.isMapFree) return
        val pattern = JsonPointer.of(step.tokens).text
        annotations.filterIsInstance<MergeByKey>().forEach { keyed ->
            sequenceMerges[pattern] = YamlSequenceMerge.ByKey(
                keyed.key,
            )
        }
        val isAppended = annotations.any { annotation -> annotation is MergeAppend }
        if (isAppended) sequenceMerges[pattern] = YamlSequenceMerge.Append
    }

    private fun childOf(step: Step, descriptor: SerialDescriptor, token: String): Step =
        step.copy(descriptor = descriptor, tokens = step.tokens + token)

    private fun requiredOf(root: SerialDescriptor): List<JsonPointer> {
        val record = Shapes.unwrapped(root)
        val isRecord = Shapes.kindOf(root) == Shapes.Kind.Record
        val indices = (0 until record.elementsCount).filter { index -> isRecord && !record.isElementOptional(index) }
        return indices.map { index -> JsonPointer.of(record.getElementName(index)) }
    }

    private data class Step(
        val descriptor: SerialDescriptor,
        val tokens: List<String>,
        val visited: Set<String>,
        val isMapFree: Boolean,
        val isReachable: Boolean,
    )
}
