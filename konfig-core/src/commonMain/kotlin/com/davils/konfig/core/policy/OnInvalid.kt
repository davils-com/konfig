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

package com.davils.konfig.core.policy

/**
 * What a store does with a configuration that a resolution rejects.
 *
 * @since 1.0.0
 */
public enum class OnInvalid {
    /**
     * Fails and keeps every text as it is.
     *
     * @since 1.0.0
     */
    Fail,

    /**
     * Removes the rejected values from the texts that hold them, so that the defaults beneath apply, and resolves
     * again.
     *
     * @since 1.0.0
     */
    Repair,
}
