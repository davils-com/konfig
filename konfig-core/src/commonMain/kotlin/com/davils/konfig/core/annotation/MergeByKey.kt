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

package com.davils.konfig.core.annotation

import kotlinx.serialization.SerialInfo

/**
 * Merges the list of a property across layers item by item, matching items by the value of [key], instead of
 * replacing the whole list. A later layer replaces the items whose key it repeats, appends new ones and removes the
 * ones it marks with `!delete`.
 *
 * ```kotlin
 * @Serializable
 * data class Server(@MergeByKey("name") val routes: List<Route> = emptyList())
 * ```
 *
 * The annotation applies to lists of the model and of lists within it; a list inside the values of a map is always
 * replaced, because the keys of a map are not known before a text is read.
 *
 * @property key the property of an item that identifies it, such as `name`.
 * @since 1.0.0
 */
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
public annotation class MergeByKey(val key: String)
