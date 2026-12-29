# Konfig

Konfig is the configuration of Davils applications: it turns a `@Serializable` model into a versioned configuration
with defaults, layers, environment overrides, secrets, schema validation, migrations, live values and a crash-safe store
on files, key-value storage or memory, and freezes every released version in a catalog, for Kotlin on the JVM, on
Kotlin/Native (`linuxX64`, `macosArm64`, `mingwX64`) and on WebAssembly (`wasmJs`). It reports through events on
[konfetti](https://github.com/davils-com/konfetti) topics, meters, spans and health in
[kollect](https://github.com/davils-com/kollect) and structured logs through `kore-kheck`, is built on
[Katalog](https://github.com/davils-com/katalog), [Knot](https://github.com/davils-com/knot),
[kaml](https://github.com/davils-com/kaml) and [Kore](https://github.com/davils-com/kore) and is published under the
[Apache License 2.0](LICENSE).

| Module | Artifact | What it holds |
|---|---|---|
| `konfig-core` | `com.davils:konfig-core` | Configuration without I/O: versioned `@Serializable` definitions, migrations, layers, environment overrides, secrets, schema validation and compatibility |
| `konfig-store` | `com.davils:konfig-store` | Live configurations on files, Web Storage or memory, with crash-safe journaled writes, history, rollback and watching |
| `konfig-catalog` | `com.davils:konfig-catalog` | Exported defaults, schemas and documentation with a lock that freezes every released version |
| `konfig-testing` | `com.davils:konfig-testing` | The migration, frozen-version and storage contracts, fakes of secret resolvers and key-value storage |
| `konfig-bom` | `com.davils:konfig-bom` | The bill of materials of every module |

Every module is a Kotlin Multiplatform library for `jvm`, `linuxX64`, `macosArm64`, `mingwX64` and `wasmJs`, written
for Kotlin 2.4 or newer. On the JVM it requires JDK 25 and is a named Java module, such as `com.davils.konfig.store`.
On Kotlin/Native it runs on Linux on x64, macOS on Apple silicon and Windows on x64, and is tested on the target of each
host. On Wasm it runs in the browser, in web workers, under Node.js, Deno and Bun, and is tested under Node.js.

## Installation

Konfig is published to the Davils repository, not to Maven Central. Declare it for the `com.davils` group only:

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository { maven("https://repo.davils.com/releases") }
            filter { includeGroupAndSubgroups("com.davils") }
        }
        mavenCentral()
    }
}
```

```kotlin
// build.gradle.kts
dependencies {
    implementation(platform("com.davils:konfig-bom:2.2.0"))
    implementation("com.davils:konfig-store")
    implementation("com.davils:konfig-catalog")
    testImplementation("com.davils:konfig-testing")
}
```

In a multiplatform project, declare it in `commonMain`; Gradle picks the artifact of each target. A Maven build names
the JVM artifacts directly, such as `com.davils:konfig-store-jvm`.

A Maven build imports the BOM, which manages the JVM artifact of every module:

```xml
<!-- pom.xml -->
<repositories>
    <repository>
        <id>davils</id>
        <url>https://repo.davils.com/releases</url>
    </repository>
</repositories>

<dependencyManagement>
    <dependencies>
        <dependency>
            <groupId>com.davils</groupId>
            <artifactId>konfig-bom</artifactId>
            <version>2.2.0</version>
            <type>pom</type>
            <scope>import</scope>
        </dependency>
    </dependencies>
</dependencyManagement>

<dependencies>
    <dependency>
        <groupId>com.davils</groupId>
        <artifactId>konfig-store-jvm</artifactId>
    </dependency>
</dependencies>
```

## Configuration

A definition turns a `@Serializable` model into a versioned configuration: defaults, layers, environment overrides,
secrets, schema validation, migrations, live values and a crash-safe store. `konfig-core` does no I/O, so the same
definition runs on a disk, in the browser or in memory.

```kotlin
@Serializable
class Server(
    @YamlComment("The port the server listens on.")
    @RequiresRestart
    val port: Int = 8080,
    val host: String = "localhost",
    val password: Secret? = null,                          // ${env:DB_PASSWORD} or ${file:db} in a text, never a value
)

val server = configuration<Server>("server") {
    version = 2
    migration(from = 1) {
        up { rename(JsonPointer.of("address"), "host") }
        down { rename(JsonPointer.of("host"), "address") }
    }
    policies { onUnknown = OnUnknown.Warn }
}

val store = configStore(applicationScope) {
    onDisk(application = "inventory")                     // JVM and Kotlin/Native: the directories of the system
    secrets { resolver(environmentSecrets()) }
    logger = engine.logger("inventory")                    // a kheck Logger, Logger.None by default
}

val config = store.openOrThrow(server) { environmentPrefix = "SERVER"; onCorrupt = OnCorrupt.Quarantine }
config.value.collect { value -> }                          // a StateFlow of the merged, validated value
config.update { value -> Server(port = 9090, host = value.host, password = value.password) }
config.rollback()
store.close()                                              // also closes the file system onDisk opened
```

A store is set up for one place: `onDisk(application)` on the JVM and Kotlin/Native, `inLocalStorage(prefix =
"inventory:")` in the browser, `inFiles(fileSystem)` on a file system of Katalog the application already has, with
`config://` for the texts and `state://konfig/` for the records of the store, or any `ConfigStorage` assigned to
`storage`. `openOrThrow` throws a `ConfigOpenException` that holds the result; `open` returns it, so that every case can
be handled.

- **Definitions and migrations** (`konfig-core`): a definition has a version and a gap-less chain of migrations on typed JSON pointers, or typed ones from an old to a new model; a downgrade follows only reversible
  steps. The schema is derived from the model with kaml-schema and checked before decoding, with the exact line and
  column of every finding. `SchemaCompatibility` compares two versions of a schema and classifies the change as
  Compatible, RequiresMigration or Breaking.
- **Layers**: defaults, includes, the file of each scope, profiles, environment variables named `PREFIX_A__B` (lists
  and maps reachable by index and key, collisions reported when the definition is built), overrides and, above all of
  them, the scopes an administrator enforces with `isEnforced`, with
  `!delete`, `@MergeByKey` and `@MergeAppend`. Writes go to one scope, keep every comment of the text and never
  contain a resolved secret.
- **Storage** (`konfig-store`): `fileStorage` on any file system of Katalog (local disk, OPFS, memory, a read-only
  archive), `keyValueStorage` on Web Storage with a prefix through `webStorageValues`, where every write
  switches all its keys at once, `memoryStorage()`, or an own `ConfigStorage`. A write of several resources runs under
  a lock with a write-ahead journal; after a crash the old or the new state holds. History, backup, restore, rollback
  and downgrade, collections of one file per item, multi-definition files through `at`, watching and optional
  coalescing of writes come with it, and corrupt files are failed, reset, restored or set aside.
- **Catalog** (`konfig-catalog`): exports the defaults, the schema and Markdown documentation of every
  definition with `index.json` and a `versions.lock` that freezes every released version, and refuses a new version
  that lowers a version, edits a released one, lacks a migration or breaks compatibility.

## Logging

A store writes one record for each of its events to the `Logger` of `kore-kheck` set in `logger`, on the child logger
`store`. Without a logger nothing is written, and a disabled level costs one check.

| Level | Record | Fields besides `konfig.definition` and `konfig.storage` |
|---|---|---|
| Info | A configuration was opened | `konfig.resources`, `konfig.version`, `konfig.migrated_from` if it was migrated only in memory |
| Info | Resources were written, also by a migration or a downgrade | `konfig.cause`, `konfig.resources`, `konfig.version`, `konfig.migrated_from` |
| Info | A configuration was reloaded, a snapshot was restored | `konfig.changes`, `konfig.snapshot` |
| Warn | An opening, a write or a reload was rejected, or a write conflicted | `konfig.outcome`, `konfig.findings`, `konfig.finding_count` |
| Error | An opening, a write or a reload failed because the storage or the store could not do it, such as a closed store | `konfig.outcome`, `konfig.failure` |
| Warn | An interrupted write was settled, coalesced changes were dropped, a snapshot was not kept | `konfig.outcome`, `konfig.code` |
| Error | A corrupt resource or manifest was set aside | `konfig.resource`, `konfig.quarantine` |
| Debug | A configuration was closed | - |

A finding is the code of the rule and the path of the value, such as `konfig.type at '/port'`; at most 16 are listed.
**No record shows a value, a text or a message of your own validation.** A path shows the keys of a map and unknown keys
as they are, so never use a secret as a key. Konfig does not know who changes a configuration; log that next to your call of `update`. `konfig-core` and
`konfig-catalog` write nothing and return what they find to the caller.

## Testing

```kotlin
server.shouldHonourMigrationContract {                      // up, down, idempotence and unknown keys of every version
    text(version = 1, name = "old address", yaml = "\$version: 1\naddress: example.org")
    current(name = "defaults", value = Server())
}
catalog.shouldHonourFrozenVersions(previous)               // released versions stay as they were shipped
StorageContract(MyStorageFixture).checks()
    .forEach { check -> test(check.toString()) { check.run() } }  // every ConfigStorage passes the same contract
```

## Security

Konfig assumes that every configuration text, include, environment override, secret reference, stored journal,
history manifest and catalog lock may come from an attacker. Configuration texts are bounded before they are read and
validated against their schema, untrusted text is shown only through `SafeText` of Kore, a secret is masked everywhere
and a resolved one is never written back, and a write that a crash interrupts is recovered to the old or the new state
under the lock of its storage. [SECURITY.md](SECURITY.md) describes the scope, the known limitations and how to report
a vulnerability.

## Building

```bash
./gradlew check
```

It needs JDK 25 and network access: besides compilation with warnings as errors, Detekt over main and test sources, the
tests on the JVM, under Node.js and on the native target of the host and coverage, it runs Trivy, the standards audit
and the Kreate assurance gate. [AGENTS.md](AGENTS.md) holds the rules every change follows and
[CONTRIBUTING.md](CONTRIBUTING.md) how a change gets in.

## License

Copyright 2026 Davils. Licensed under the [Apache License, Version 2.0](LICENSE).
