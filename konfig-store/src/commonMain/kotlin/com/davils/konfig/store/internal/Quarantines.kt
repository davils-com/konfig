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

import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceStamp
import com.davils.konfig.store.storage.ResourceWrite

private const val YAML: String = ".yaml"

internal object Quarantines {
    const val CORRUPT: String = "corrupt"

    const val CONFLICT: String = "conflict"

    fun isQuarantine(name: String): Boolean = ".$CORRUPT-" in name || ".$CONFLICT-" in name

    suspend fun moved(storage: ConfigStorage, quarantine: Quarantine, millis: Long): Resource? {
        val resource = quarantine.resource
        val base = resource.name.removeSuffix(YAML)
        val extension = YAML.takeIf { resource.name.endsWith(YAML) }.orEmpty()
        val names = (1..StoreLimits.MAX_QUARANTINE_ATTEMPTS).asSequence().mapNotNull { attempt ->
            val suffix = "-$attempt".takeIf { attempt > 1 }.orEmpty()
            Resource.parseOrNull(resource.area, "$base.${quarantine.kind}-$millis$suffix$extension")
        }
        val target = names.firstOrNull { candidate -> isFresh(storage, candidate, quarantine.text) } ?: return null
        val deleted = storage.delete(resource, ifUnchanged = quarantine.stamp)
        return target.takeIf { deleted == ResourceWrite.Written }
    }

    private suspend fun isFresh(storage: ConfigStorage, target: Resource, text: String): Boolean {
        val written = storage.write(
            resource = target,
            text = text,
            ifUnchanged = ResourceStamp.ABSENT,
            isPrivate = true,
        )
        return written == ResourceWrite.Written
    }
}
