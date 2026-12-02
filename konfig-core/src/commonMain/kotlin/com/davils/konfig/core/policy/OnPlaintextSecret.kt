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
 * What a resolution and a planner do with a secret stored in plain text in a configuration text instead of as a
 * reference such as `${env:DATABASE_PASSWORD}`.
 *
 * @since 1.0.0
 */
public enum class OnPlaintextSecret {
    /**
     * Allows it without a report.
     *
     * @since 1.0.0
     */
    Allow,

    /**
     * Allows it and reports a warning.
     *
     * @since 1.0.0
     */
    Warn,

    /**
     * Rejects the configuration and refuses to write a secret in plain text.
     *
     * @since 1.0.0
     */
    Refuse,
}
