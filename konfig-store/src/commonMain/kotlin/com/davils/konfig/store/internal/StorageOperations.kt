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

package com.davils.konfig.store.internal

import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceRead
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite
import com.davils.konfig.store.storage.StorageFailure

internal suspend fun ConfigStorage.stampOf(resource: Resource, maxSize: Long): Attempt<ResourceStamp> =
    when (val read = read(resource, maxSize)) {
        is ResourceRead.Present -> Attempt.Ok(read.stamp)
        ResourceRead.Absent -> Attempt.Ok(ResourceStamp.ABSENT)
        is ResourceRead.TooLarge -> Attempt.Refused(resource, StorageFailure.TooLarge)
        is ResourceRead.Failed -> Attempt.Refused(resource, read.failure)
    }

internal suspend fun ConfigStorage.restored(resource: Resource, text: String?, current: ResourceStamp): ResourceWrite {
    if (text == null) return delete(resource, ifUnchanged = current)
    return write(resource = resource, text = text, ifUnchanged = current, isPrivate = false)
}
