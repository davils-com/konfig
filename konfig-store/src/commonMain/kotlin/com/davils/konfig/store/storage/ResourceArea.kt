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

package com.davils.konfig.store.storage

/**
 * The area of a [ConfigStorage] a [Resource] lies in.
 *
 * @since 1.0.0
 */
public enum class ResourceArea {
    /**
     * The texts of the configurations, which people read and edit.
     *
     * @since 1.0.0
     */
    Config,

    /**
     * The state of the store: the journals of its writes, the manifests and the texts of its histories and its
     * locks. The application hands the place of this area to the storage, so the store never chooses a place of its
     * own; it may hold secrets of the texts it keeps and is written as privately as the storage can.
     *
     * @since 1.0.0
     */
    State,
}
