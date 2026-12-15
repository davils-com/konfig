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

package com.davils.konfig.core.migration

import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.node.int
import com.davils.kaml.core.node.yamlMapping
import com.davils.kaml.core.node.yamlScalar
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.configuration
import com.davils.konfig.core.fixture.LegacyServer
import com.davils.konfig.core.fixture.SERVER
import com.davils.konfig.core.fixture.Server
import com.davils.konfig.core.fixture.documentOf
import com.davils.konfig.core.fixture.linesOf
import com.davils.konfig.core.internal.NodePaths
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.serialization.builtins.serializer
import kotlin.coroutines.cancellation.CancellationException

private const val SERVER_TEXT: String = "server"
private const val HOST_A_TEXT: String = "host: a\n"
private const val DATABASE_TEXT: String = "database"
private const val POOL_2_TEXT: String = "pool: 2\n"
private const val MISSING_TEXT: String = "missing"
private const val HOST_A_TEXT_2: String = "host: a"
private const val DATABASE_TEXT_2: String = "database:"

private const val ADDRESS: String = "address"
private const val HOST: String = "host"
private const val PORT: String = "port"
private const val SHIFT: Int = 1000

private val ADDRESS_POINTER: JsonPointer = JsonPointer.of(ADDRESS)
private val HOST_POINTER: JsonPointer = JsonPointer.of(HOST)
private val PORT_POINTER: JsonPointer = JsonPointer.of(PORT)

private val REVERSIBLE: ConfigDefinition<Server> = configuration(SERVER_TEXT) {
    version = 3
    migration(from = 1) {
        up { rename(ADDRESS_POINTER, HOST) }
        down { rename(HOST_POINTER, ADDRESS) }
    }
    migration(from = 2) {
        up { transform(PORT_POINTER) { port -> yamlScalar(port.int()?.plus(SHIFT) ?: 0) } }
        down { transform(PORT_POINTER) { port -> yamlScalar(port.int()?.minus(SHIFT) ?: 0) } }
    }
}

private fun contentOf(text: String): YamlNode = documentOf(SERVER, text).content

private fun MigrationChain.migrated(text: String, from: Int, to: Int, at: JsonPointer = JsonPointer.ROOT): YamlNode =
    migrate(
        content = contentOf(text),
        from = from,
        to = to,
        at = at,
    ).shouldBeInstanceOf<MigrationOutcome.Migrated>().content

private fun MigrationChain.failure(text: String, from: Int, to: Int, at: JsonPointer = JsonPointer.ROOT) = migrate(
    content = contentOf(text),
    from = from,
    to = to,
    at = at,
).shouldBeInstanceOf<MigrationOutcome.Failed>().diagnostic

private fun chainOf(step: NodeEditor.() -> Unit): MigrationChain = configuration<Server>(SERVER_TEXT) {
    version = 2
    migration(from = 1) { up(step) }
}.migrations

class MigrationChainTest : FunSpec({
    context("a chain") {
        test("migrates up and down step by step") {
            val chain = REVERSIBLE.migrations

            chain.migrated("address: a\nport: 1\n", from = 1, to = 3) shouldBe contentOf("host: a\nport: 1001\n")
            chain.migrated("host: a\nport: 1001\n", from = 3, to = 1) shouldBe contentOf("address: a\nport: 1\n")
            chain.migrated(HOST_A_TEXT, from = 2, to = 2) shouldBe contentOf(HOST_A_TEXT)
            chain.oldest shouldBe 1
            chain.isReversible shouldBe true
            chain.toString() shouldBe "MigrationChain(oldest=1, version=3, isReversible=true)"
        }

        test("knows which versions it can reach") {
            val chain = REVERSIBLE.migrations

            chain.canReach(from = 1, to = 3) shouldBe true
            chain.canReach(from = 3, to = 1) shouldBe true
            chain.canReach(from = 0, to = 3) shouldBe false
            chain.canReach(from = 1, to = 4) shouldBe false
            chain.failure("a: 1\n", from = 4, to = 1).code shouldBe ConfigurationViolationCodes.MIGRATION_FAILED
        }

        test("downgrades only across reversible steps") {
            val partly = configuration<Server>(SERVER_TEXT) {
                version = 3
                migration(from = 1) { up { remove(ADDRESS_POINTER) } }
                migration(from = 2) {
                    up { rename(ADDRESS_POINTER, HOST) }
                    down { rename(HOST_POINTER, ADDRESS) }
                }
            }.migrations

            partly.isReversible shouldBe false
            partly.canReach(from = 3, to = 2) shouldBe true
            partly.canReach(from = 3, to = 1) shouldBe false
            val diagnostic = partly.failure(HOST_A_TEXT, from = 3, to = 1)
            diagnostic.code shouldBe ConfigurationViolationCodes.IRREVERSIBLE
            partly.migrations.first().toString() shouldBe "Migration(1 -> 2, isReversible=false)"
        }

        test("fails a step that throws, naming only the type of the exception, and keeps the content") {
            val chain = chainOf { error("hunter2") }

            val outcome = chain.migrate(contentOf(HOST_A_TEXT), from = 1, to = 2)

            val diagnostic = outcome.shouldBeInstanceOf<MigrationOutcome.Failed>().diagnostic
            diagnostic.code shouldBe ConfigurationViolationCodes.MIGRATION_FAILED
            diagnostic.message shouldBe "The migration from version 1 to 2 failed with IllegalStateException"
            diagnostic.message shouldNotContain "hunter2"
            outcome.toString() shouldBe "Failed(konfig.migration-failed)"
        }

        test("reports a cancellation the migration throws as a failed migration instead of ending the caller") {
            val chain = chainOf { throw CancellationException("stop") }

            chain.failure(HOST_A_TEXT, from = 1, to = 2).code shouldBe ConfigurationViolationCodes.MIGRATION_FAILED
        }

        test("migrates a text included at a pointer within its fragment and refuses to move values out of it") {
            val inside = chainOf {
                move(
                    from = JsonPointer.of(DATABASE_TEXT, "size"),
                    to = JsonPointer.of(DATABASE_TEXT, "pool"),
                )
            }
            val outside = chainOf { move(from = JsonPointer.of(DATABASE_TEXT, "pool"), to = JsonPointer.of("pool")) }
            val at = JsonPointer.of(DATABASE_TEXT)

            inside.migrated(text = "size: 2\n", from = 1, to = 2, at = at) shouldBe contentOf(POOL_2_TEXT)
            outside.failure(text = POOL_2_TEXT, from = 1, to = 2, at = at).code shouldBe
                ConfigurationViolationCodes.MIGRATION_CROSSES_FRAGMENT
            chainOf {
                remove(
                    at,
                )
            }.migrated(text = POOL_2_TEXT, from = 1, to = 2, at = at) shouldBe yamlMapping(emptyList())
        }

        test("round-trips every document up and down without losing a value") {
            val keys = Arb.map(Arb.string(minSize = 1, maxSize = 8), Arb.int(), maxSize = 8)
            checkAll(keys, Arb.string(maxSize = 16), Arb.int(min = 0, max = SHIFT)) { extra, address, port ->
                val unknown = extra.filterKeys { key -> key != ADDRESS && key != HOST && key != PORT }
                val original = yamlMapping {
                    ADDRESS to address
                    PORT to port
                    unknown.forEach { (key, value) -> key to value }
                }
                val chain = REVERSIBLE.migrations

                val up = chain.migrate(original, from = 1, to = 3).shouldBeInstanceOf<MigrationOutcome.Migrated>()
                val down = chain.migrate(up.content, from = 3, to = 1).shouldBeInstanceOf<MigrationOutcome.Migrated>()

                down.content shouldBe original
                val keys = NodePaths.entriesOf(up.content).map { entry -> entry.key }
                unknown.keys.forEach { key -> keys shouldContain yamlScalar(key) }
            }
        }
    }

    context("the editor") {
        test("reads, sets, appends, moves, renames, transforms and removes by pointer") {
            val edited = chainOf {
                has(HOST_POINTER) shouldBe true
                get(JsonPointer.of(MISSING_TEXT)) shouldBe null
                set(JsonPointer.of(DATABASE_TEXT, "pool"), yamlScalar(2))
                set(JsonPointer.of("tags", "-"), yamlScalar("b"))
                setIfAbsent(HOST_POINTER, yamlScalar("ignored"))
                setIfAbsent(PORT_POINTER, yamlScalar(1))
                move(from = JsonPointer.of(MISSING_TEXT), to = JsonPointer.of("nowhere"))
                rename(JsonPointer.of(MISSING_TEXT), "nowhere")
                transform(JsonPointer.of(MISSING_TEXT)) { yamlScalar("never") }
                remove(JsonPointer.of("labels"))
                toString() shouldBe "NodeEditor(Mapping)"
            }

            val migrated = edited.migrated(
                linesOf(HOST_A_TEXT_2, "tags: [a]", "labels: {x: y}"),
                from = 1,
                to = 2,
            )

            migrated shouldBe contentOf(
                linesOf(HOST_A_TEXT_2, "tags: [a, b]", DATABASE_TEXT_2, "  pool: 2", "port: 1"),
            )
        }

        test("edits every item of a sequence or every value of a mapping") {
            val chain = chainOf {
                each(JsonPointer.of("routes")) { rename(JsonPointer.of("to"), "target") }
                each(JsonPointer.of("labels")) { set(JsonPointer.ROOT, yamlScalar("x")) }
                each(HOST_POINTER) { set(JsonPointer.ROOT, yamlScalar("never")) }
            }

            val migrated = chain.migrated(
                linesOf(HOST_A_TEXT_2, "routes:", "  - name: r", "    to: /r", "labels: {a: b}"),
                from = 1,
                to = 2,
            )

            migrated shouldBe contentOf(
                linesOf(HOST_A_TEXT_2, "routes:", "  - name: r", "    target: /r", "labels: {a: x}"),
            )
        }

        test("converts a value through serializers and fails on one it cannot read") {
            val chain = chainOf {
                convert(PORT_POINTER, Int.serializer(), String.serializer()) { port -> "p$port" }
            }

            chain.migrated("port: 1\n", from = 1, to = 2) shouldBe contentOf("port: p1\n")
            chain.failure("port: [1]\n", from = 1, to = 2).message shouldContain "IllegalStateException"
        }

        test("fails a step that sets beyond the end of a sequence or renames onto an existing key") {
            chainOf { set(JsonPointer.of("tags", "3"), yamlScalar("x")) }
                .failure("tags: [a]\n", from = 1, to = 2)
                .code shouldBe ConfigurationViolationCodes.MIGRATION_FAILED
            chainOf { rename(HOST_POINTER, PORT) }
                .failure("host: a\nport: 1\n", from = 1, to = 2)
                .code shouldBe ConfigurationViolationCodes.MIGRATION_FAILED
        }
    }

    context("a typed migration") {
        test("reads the old model, writes the new one and keeps the keys the old model does not know") {
            val typed = configuration<Server>(SERVER_TEXT) {
                version = 2
                migrate<LegacyServer, Server>(
                    from = 1,
                    down = { server -> LegacyServer(server.host, server.port) },
                ) { legacy ->
                    Server(host = legacy.address, port = legacy.port)
                }
            }.migrations

            val up = typed.migrated(
                linesOf("address: a", "port: 1", "custom:", "  deep: true"),
                from = 1,
                to = 2,
            )
            val down = typed.migrated("host: b\nport: 2\n", from = 2, to = 1)

            val server = SERVER.revealing.decodeFromNode(Server.serializer(), up)
            server.host shouldBe "a"
            NodePaths.valueAt(
                up,
                JsonPointer.of("custom", "deep"),
            ) shouldBe yamlScalar(true)
            down shouldBe contentOf("address: b\nport: 2\n")
            typed.isReversible shouldBe true
        }

        test("fails on a text the old model cannot read") {
            val typed = configuration<Server>(SERVER_TEXT) {
                version = 2
                migrate<LegacyServer, Server>(from = 1) { legacy -> Server(host = legacy.address) }
            }.migrations

            typed.failure("port: nope\n", from = 1, to = 2).code shouldBe ConfigurationViolationCodes.MIGRATION_FAILED
            typed.canReach(from = 2, to = 1) shouldBe false
        }
    }

    context("edges") {
        test("reaches no version below the oldest and passes a failure through later steps") {
            val failing = configuration<Server>(SERVER_TEXT) {
                version = 3
                migration(from = 1) { up { error("first") } }
                migration(from = 2) { up { remove(HOST_POINTER) } }
            }.migrations

            REVERSIBLE.migrations.canReach(from = 1, to = 0) shouldBe false
            failing.failure(HOST_A_TEXT, from = 1, to = 3).message shouldContain "1 to 2"
            SERVER.migrations.oldest shouldBe 1
            SERVER.migrations.isReversible shouldBe true
        }

        test("names an exception without a name as an exception") {
            val chain = chainOf { throw object : IllegalArgumentException("hidden") {} }

            val failure = chain.failure(HOST_A_TEXT, from = 1, to = 2)

            failure.message shouldBe "The migration from version 1 to 2 failed with an exception"
        }

        test("keeps an unknown key inside a record the new model lacks, but never over a value it writes") {
            val back = configuration<LegacyServer>("legacy") {
                version = 2
                migrate(from = 1, old = Server.serializer(), new = LegacyServer.serializer()) { server ->
                    LegacyServer(address = server.host, port = server.port)
                }
            }.migrations

            val migrated = back.migrated(
                linesOf(HOST_A_TEXT_2, "address: old", DATABASE_TEXT_2, "  extra: 1"),
                from = 1,
                to = 2,
            )

            migrated shouldBe contentOf(
                linesOf("address: a", "port: 8080", DATABASE_TEXT_2, "  extra: 1"),
            )
        }
    }
})
