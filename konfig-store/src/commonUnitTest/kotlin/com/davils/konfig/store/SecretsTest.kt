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

package com.davils.konfig.store

import com.davils.katalog.core.memory.memoryProvider
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.Scheme
import com.davils.knot.environment.environment
import com.davils.konfetti.testing.EventRecorder
import com.davils.konfetti.testing.testEventBus
import com.davils.konfig.core.secret.SecretResolution
import com.davils.konfig.core.secret.SecretResolver
import com.davils.konfig.core.secret.environmentSecrets
import com.davils.konfig.store.fixture.MEMORY
import com.davils.konfig.store.fixture.RecordingLogger
import com.davils.konfig.store.fixture.SERVER
import com.davils.konfig.store.fixture.config
import com.davils.konfig.store.fixture.linesOf
import com.davils.konfig.store.fixture.opened
import com.davils.konfig.store.fixture.put
import com.davils.konfig.store.fixture.textOf
import com.davils.konfig.store.fixture.withFiles
import com.davils.konfig.store.fixture.withStore
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.Resource
import com.davils.konfig.store.storage.ResourceArea
import com.davils.konfig.store.storage.ResourceListing
import com.davils.konfig.store.storage.memoryStorage
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.Codepoint
import io.kotest.property.arbitrary.alphanumeric
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext

private const val SECRETS_ROOT: String = "memory://secrets"

private const val SERVER_YAML: String = "server.yaml"
private const val REFERENCE: String = $$"${env:DB_PASSWORD}"
private const val ITERATIONS: Int = 12
private const val SECRET_SIZE: Long = 16L
private const val MIN_LENGTH: Int = 8
private const val MAX_LENGTH: Int = 24

private val SECRETS: Arb<String> =
    Arb.string(MIN_LENGTH..MAX_LENGTH, Codepoint.alphanumeric()).map { text -> "S3cr3t-$text" }

private val REFERENCED: String = linesOf(
    "password: $REFERENCE",
    "tokens:",
    "  - $REFERENCE",
    "keys:",
    "  main: $REFERENCE",
)

private suspend fun revealed(resolver: SecretResolver, locator: String): String {
    val resolved = resolver.resolve(locator).shouldBeInstanceOf<SecretResolution.Resolved>()
    return resolved.secret.reveal()
}

private suspend fun ConfigStorage.everyText(area: ResourceArea, directory: String = ""): List<String> {
    val names = when (val listing = list(area, directory)) {
        is ResourceListing.Listed -> listing.names
        is ResourceListing.Failed -> emptyList()
    }
    val texts = names.mapNotNull { name ->
        val parts = listOf(directory, name).filter(String::isNotEmpty)
        val path = parts.joinToString("/")
        textOf(Resource(area, path))
    }
    val nested = listOf("server", "server/blobs").filter { directory.isEmpty() && area == ResourceArea.State }
    return texts + nested.flatMap { found -> everyText(area, found) }
}

class SecretsTest : FunSpec({
    coroutineTestScope = true

    context("a resolved secret") {
        test("never reaches a text, the history, a diagnostic, an event, a log, an inspection or a description") {
            checkAll(ITERATIONS, SECRETS) { secret ->
                val storage = memoryStorage()
                storage.put(config(SERVER_YAML), REFERENCED)
                val scope = CoroutineScope(currentCoroutineContext() + Job())
                val bus = testEventBus(scope)
                val recorder = EventRecorder<ConfigEvent>()
                bus.declare(ConfigEvent.TOPIC)
                bus[ConfigEvent.TOPIC].consume("recorder") { handle(recorder::record) }
                val shown = mutableListOf<String>()
                val logger = RecordingLogger()
                val variables = environment { variable(name = "DB_PASSWORD", value = secret) }
                withStore(storage, block = {
                    environment = variables
                    secrets { resolver(environmentSecrets(variables)) }
                    events = bus
                    this.logger = logger
                }) { store ->
                    val config = store.opened(SERVER)
                    val value = config.value.value
                    value.password?.reveal() shouldBe secret
                    value.tokens.single().reveal() shouldBe secret
                    value.keys.getValue("main").reveal() shouldBe secret
                    val updated = config.update { server -> server.copy(port = 1, tags = listOf("a")) }
                    val backup = config.backup("kept")
                    config.reload()
                    shown += listOf(updated.toString(), backup.toString(), config.toString(), store.toString())
                    shown += config.inspect().text
                    shown += config.inspect().toString()
                    shown += config.warnings.value.map { diagnostic -> diagnostic.toString() }
                    shown += config.history().map { snapshot -> snapshot.toString() }
                    shown += value.toString()
                    storage.textOf(config(SERVER_YAML)).orEmpty() shouldContain REFERENCE
                }
                shown += recorder.payloads.map { event -> event.toString() }
                logger.records.shouldNotBeEmpty()
                shown += logger.records.map { record -> record.shown }
                shown += storage.everyText(ResourceArea.Config)
                shown += storage.everyText(ResourceArea.State)
                scope.cancel()
                shown.forEach { text -> text shouldNotContain secret }
            }
        }
    }

    context("the resolver of files") {
        test("reads a file below its root without its final line break") {
            val provider = memoryProvider()
            provider.put(path = "secrets/db", text = "hunter2\n")
            provider.put(path = "secrets/windows", text = "hunter3\r\n")
            withFiles(provider) { files ->
                val resolver = fileSecrets(files, Path.parse(SECRETS_ROOT))
                resolver.scheme shouldBe FILE_SCHEME
                revealed(resolver, "db") shouldBe "hunter2"
                revealed(resolver, "windows") shouldBe "hunter3"
                resolver.resolve("missing") shouldBe SecretResolution.Missing
                resolver.resolve("../outside") shouldBe SecretResolution.Missing
                resolver.resolve("") shouldBe SecretResolution.Missing
                resolver.toString() shouldNotContain "hunter"
            }
        }

        test("reads a file of the largest size and refuses a larger one before reading it") {
            val provider = memoryProvider()
            provider.put(path = "secrets/exact", text = "a".repeat(SECRET_SIZE.toInt()))
            provider.put(path = "secrets/large", text = "a".repeat(SECRET_SIZE.toInt() + 1))
            provider.directory("secrets/folder")
            withFiles(provider) { files ->
                val resolver = fileSecrets(files, Path.parse(SECRETS_ROOT), maxSize = SECRET_SIZE)
                resolver.resolve("exact").shouldBeInstanceOf<SecretResolution.Resolved>()
                resolver.resolve("large") shouldBe SecretResolution.Failed
                resolver.resolve("folder") shouldBe SecretResolution.Failed
            }
        }

        test("fails where the file system does") {
            withFiles(memoryProvider()) { files ->
                val resolver = fileSecrets(
                    files,
                    Path.root(
                        Scheme
                            .of("none"),
                    ),
                )
                resolver.resolve("db") shouldBe SecretResolution.Failed
                MEMORY.value shouldBe "memory"
            }
        }

        test("takes a largest size between 1 and the hard limit") {
            withFiles(memoryProvider()) { files ->
                val root = Path.parse(SECRETS_ROOT)
                fileSecrets(files, root, maxSize = StoreLimits.HARD_SECRET_SIZE).scheme shouldBe FILE_SCHEME
                shouldThrow<IllegalArgumentException> { fileSecrets(files, root, maxSize = 0L) }
                shouldThrow<IllegalArgumentException> { fileSecrets(files, root, StoreLimits.HARD_SECRET_SIZE + 1L) }
            }
        }
    }
})
