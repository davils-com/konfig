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

package com.davils.konfig.core.change

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.internal.Pointers
import com.davils.konfig.core.layer.ConfigOrigins

/**
 * Computes the changes between two values of a configuration.
 *
 * @since 1.0.0
 */
public object ConfigChanges {
    /**
     * Returns one change per value that differs between [before] and [after]; a secret whose value changed while
     * its reference stayed, such as a rotated password, is a change as well.
     *
     * @param T the type of the model.
     * @param definition the configuration.
     * @param before the value before.
     * @param after the value after.
     * @param origins the origins of the resolution of [after].
     * @param cause why the values differ.
     * @return the changes, in the order of a JSON patch from [before] to [after]; if a value cannot be written as
     * YAML, one change of the whole configuration that requires a restart.
     * @since 1.0.0
     */
    public fun <T> between(
        definition: ConfigDefinition<T>,
        before: T,
        after: T,
        origins: ConfigOrigins,
        cause: ConfigChangeCause,
    ): List<ConfigChange> {
        val old = definition.encodedOrNull(before)
        val new = definition.encodedOrNull(after)
        if (old == null || new == null) {
            return listOf(
                ConfigChange(
                    pointer = JsonPointer.ROOT,
                    origin = origins.originOf(JsonPointer.ROOT),
                    cause = cause,
                    isRestartRequired = true,
                ),
            )
        }
        return Pointers.changed(old, new, definition.limits.yaml).map { pointer ->
            ConfigChange(
                pointer = pointer,
                origin = origins.originOf(pointer),
                cause = cause,
                isRestartRequired = definition.walk.restartAt(pointer, new) != null,
            )
        }
    }
}
