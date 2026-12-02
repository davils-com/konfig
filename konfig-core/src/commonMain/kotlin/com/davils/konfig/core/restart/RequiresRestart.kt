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

package com.davils.konfig.core.restart

import kotlinx.serialization.SerialInfo

/**
 * Marks a property whose new value only takes effect after a restart, such as the port a server listens on.
 *
 * A [RestartHolding] keeps the value the program started with for the property and everything below it, and lists
 * the property as pending until the program restarts or accepts the new value.
 *
 * @since 1.0.0
 */
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
public annotation class RequiresRestart
