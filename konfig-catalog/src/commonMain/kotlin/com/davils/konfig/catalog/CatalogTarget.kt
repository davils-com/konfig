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

package com.davils.konfig.catalog

/**
 * Where [ExportPlan.write] puts the files of a catalog, such as a directory of a file system through
 * [catalogTarget].
 *
 * An implementation writes each file as a whole, ideally atomically, and creates the directories above it. It
 * signals a failure by throwing; the write of the plan stops there and reports it.
 *
 * @since 1.0.0
 */
public interface CatalogTarget {
    /**
     * Writes [text] to the file at [path], replacing what is there.
     *
     * @param path the path relative to the directory of the catalog, separated by `/`, see [CatalogPaths].
     * @param text the content.
     * @since 1.0.0
     */
    public suspend fun write(path: String, text: String)
}
