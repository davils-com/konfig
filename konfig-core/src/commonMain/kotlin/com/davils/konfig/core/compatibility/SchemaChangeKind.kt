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

package com.davils.konfig.core.compatibility

/**
 * What changed between two schemas of a definition, and what the change means on its own.
 *
 * @property compatibility [Compatibility.Compatible] for a change every older text survives,
 * [Compatibility.RequiresMigration] for one that needs a migration, and [Compatibility.Breaking] for one that no
 * migration can make safe.
 * @since 1.0.0
 */
public enum class SchemaChangeKind(public val compatibility: Compatibility) {
    /**
     * A value has a type the older texts may not have, such as a text that became a number or a value that may no
     * longer be `null`.
     *
     * @since 1.0.0
     */
    TypeChanged(Compatibility.RequiresMigration),

    /**
     * A value accepts more types than before, such as a value that may now be `null`.
     *
     * @since 1.0.0
     */
    TypeWidened(Compatibility.Compatible),

    /**
     * A property is new and has a default.
     *
     * @since 1.0.0
     */
    PropertyAdded(Compatibility.Compatible),

    /**
     * A property is gone, so its value in an older text is no longer read.
     *
     * @since 1.0.0
     */
    PropertyRemoved(Compatibility.RequiresMigration),

    /**
     * A property must be set that older texts may lack.
     *
     * @since 1.0.0
     */
    RequiredAdded(Compatibility.RequiresMigration),

    /**
     * A property no longer needs to be set.
     *
     * @since 1.0.0
     */
    RequiredRemoved(Compatibility.Compatible),

    /**
     * A constant of an enum is gone.
     *
     * @since 1.0.0
     */
    EnumValueRemoved(Compatibility.RequiresMigration),

    /**
     * A constant of an enum is new.
     *
     * @since 1.0.0
     */
    EnumValueAdded(Compatibility.Compatible),

    /**
     * A constraint got stricter: a higher minimum, a lower maximum, a shorter length, fewer items, a new pattern,
     * format or divisor.
     *
     * @since 1.0.0
     */
    ConstraintTightened(Compatibility.RequiresMigration),

    /**
     * A constraint got looser or is gone.
     *
     * @since 1.0.0
     */
    ConstraintLoosened(Compatibility.Compatible),

    /**
     * The default of a property changed; a hint, because a text that omits the value now gets another one.
     *
     * @since 1.0.0
     */
    DefaultChanged(Compatibility.Compatible),

    /**
     * A subtype of a sealed value is gone.
     *
     * @since 1.0.0
     */
    SubtypeRemoved(Compatibility.RequiresMigration),

    /**
     * A subtype of a sealed value is new.
     *
     * @since 1.0.0
     */
    SubtypeAdded(Compatibility.Compatible),

    /**
     * The keys a map accepts changed.
     *
     * @since 1.0.0
     */
    MapKeyChanged(Compatibility.RequiresMigration),

    /**
     * A property that held secrets no longer does; final, because a secret would be read and shown as plain text.
     *
     * @since 1.0.0
     */
    NoLongerSecret(Compatibility.Breaking),

    /**
     * A property holds secrets now.
     *
     * @since 1.0.0
     */
    BecameSecret(Compatibility.Compatible),

    /**
     * A property needs a restart now.
     *
     * @since 1.0.0
     */
    RestartAdded(Compatibility.Compatible),

    /**
     * A property no longer needs a restart.
     *
     * @since 1.0.0
     */
    RestartRemoved(Compatibility.Compatible),

    /**
     * A list merges across layers in another way.
     *
     * @since 1.0.0
     */
    MergeChanged(Compatibility.Compatible),
}
