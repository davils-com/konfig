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

package com.davils.konfig.store

/**
 * What a store does with a resource written by a newer version of the definition than its own.
 *
 * @since 1.0.0
 */
public enum class OnNewer {
    /**
     * Opening fails with [Opening.TooNew] and a reload keeps the last good value.
     *
     * @since 1.0.0
     */
    Fail,

    /**
     * The resource is read as it is, without a migration, and the configuration is read-only: every write is refused
     * with [ConfigResult.ReadOnly], so that the newer text is never written over.
     *
     * @since 1.0.0
     */
    ReadOnly,
}
