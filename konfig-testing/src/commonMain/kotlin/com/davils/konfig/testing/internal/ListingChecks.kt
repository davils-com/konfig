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

package com.davils.konfig.testing.internal

import com.davils.konfig.store.StoreLimits
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.StorageFailure
import com.davils.konfig.testing.internal.ContractTexts.config
import com.davils.konfig.testing.internal.ContractTexts.put
import com.davils.konfig.testing.internal.ContractTexts.state
import com.davils.konfig.testing.storage.StorageCheck
import com.davils.konfig.testing.storage.StorageFixture

private const val ALPHA: String = "alpha.yaml"
private const val BETA: String = "beta.yaml"
private const val HOSTS: String = "hosts"
private const val MANY: String = "many"

private val TOO_MANY: ResourceListing = ResourceListing.Failed(StorageFailure.TooMany)

internal class ListingChecks(fixture: StorageFixture, private val isLimitChecked: Boolean) {
    private val group: CheckGroup = CheckGroup("listing", fixture)

    fun checks(): List<StorageCheck> = listOf(
        group.check("lists the resources directly in a directory") { storage ->
            storage.put(config(ALPHA), ContractTexts.TEXT)
            storage.put(config(BETA), ContractTexts.TEXT)
            storage.put(config("$HOSTS/$ALPHA"), ContractTexts.TEXT)
            val root = storage.list(ResourceArea.Config, "")
            expect("Listing the root", root) toBe ResourceListing.Listed(listOf(ALPHA, BETA))
            val hosts = storage.list(ResourceArea.Config, HOSTS)
            expect("Listing a directory", hosts) toBe ResourceListing.Listed(listOf(ALPHA))
        },
        group.check("lists nothing in a missing directory") { storage ->
            val listed = storage.list(ResourceArea.Config, "missing")
            expect("Listing a missing directory", listed) toBe ResourceListing.Listed(emptyList())
        },
        group.check("lists the state apart from the configuration") { storage ->
            storage.put(config("$HOSTS/$ALPHA"), ContractTexts.TEXT)
            storage.put(state("$HOSTS/journal"), ContractTexts.TEXT)
            val listed = storage.list(ResourceArea.State, HOSTS)
            expect("Listing the state", listed) toBe ResourceListing.Listed(listOf("journal"))
        },
        group.check("lists no deleted resource") { storage ->
            storage.put(config(ALPHA), ContractTexts.TEXT)
            storage.put(config(BETA), ContractTexts.TEXT)
            storage.delete(config(ALPHA), null)
            expect("Listing", storage.list(ResourceArea.Config, "")) toBe ResourceListing.Listed(listOf(BETA))
        },
    ) +
        listOfNotNull(limitCheck().takeIf { isLimitChecked })

    private fun limitCheck(): StorageCheck =
        group.check("lists as many resources as allowed and refuses one more") { storage ->
            repeat(StoreLimits.MAX_LISTED_RESOURCES) { index -> storage.put(config("$MANY/r$index"), "") }
            val names = (0 until StoreLimits.MAX_LISTED_RESOURCES).map { index -> "r$index" }
            val listed = storage.list(ResourceArea.Config, MANY)
            expect("A full listing", listed) toBe ResourceListing.Listed(names)
            storage.put(config("$MANY/last"), "")
            val refused = storage.list(ResourceArea.Config, MANY)
            expect("Listing one resource too many", refused) toBe TOO_MANY
        }
}
