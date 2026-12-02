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

import com.davils.konfig.core.restart.RequiresRestart
import com.davils.konfig.core.secret.SecretSerializer
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.descriptors.elementDescriptors
import kotlinx.serialization.descriptors.nonNullOriginal

@OptIn(ExperimentalSerializationApi::class)
internal object Shapes {
    private const val KEY: Int = 0

    private const val VALUE: Int = 1

    private const val SUBCLASSES: Int = 1

    private val KINDS: Map<SerialKind, Kind> = mapOf(
        StructureKind.CLASS to Kind.Record,
        StructureKind.OBJECT to Kind.Record,
        StructureKind.LIST to Kind.Items,
        StructureKind.MAP to Kind.Entries,
        PolymorphicKind.SEALED to Kind.Sealed,
    )

    fun unwrapped(descriptor: SerialDescriptor): SerialDescriptor {
        val isWrapper = descriptor.isInline && !isSecret(descriptor)
        return descriptor.takeUnless { isWrapper } ?: descriptor.getElementDescriptor(0)
    }

    fun isSecret(descriptor: SerialDescriptor): Boolean = descriptor.nonNullOriginal === SecretSerializer.descriptor

    fun kindOf(descriptor: SerialDescriptor): Kind {
        val kind = unwrapped(descriptor).kind
        val isLeaf = isSecret(descriptor) || kind is PrimitiveKind || kind == SerialKind.ENUM
        return Kind.Leaf.takeIf { isLeaf } ?: KINDS[kind] ?: Kind.Opaque
    }

    fun itemOf(descriptor: SerialDescriptor): SerialDescriptor = unwrapped(descriptor).getElementDescriptor(0)

    fun valueOf(descriptor: SerialDescriptor): SerialDescriptor = unwrapped(descriptor).getElementDescriptor(VALUE)

    fun keyOf(descriptor: SerialDescriptor): SerialDescriptor = unwrapped(descriptor).getElementDescriptor(KEY)

    fun subclassesOf(descriptor: SerialDescriptor): List<SerialDescriptor> {
        val subclasses = unwrapped(descriptor).getElementDescriptor(SUBCLASSES)
        return subclasses.elementDescriptors.toList()
    }

    fun isRestartRequired(descriptor: SerialDescriptor, index: Int): Boolean =
        descriptor.getElementAnnotations(index).any { annotation -> annotation is RequiresRestart }

    enum class Kind {
        Record,
        Items,
        Entries,
        Sealed,
        Leaf,
        Opaque,
    }
}
