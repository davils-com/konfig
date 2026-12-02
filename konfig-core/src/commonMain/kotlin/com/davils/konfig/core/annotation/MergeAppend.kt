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
 * Merges the list of a property across layers by appending the items of a later layer to those of an earlier one,
 * instead of replacing the whole list. The same limits as for [MergeByKey] apply.
 *
 * @since 1.0.0
 */
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
public annotation class MergeAppend
