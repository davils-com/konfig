# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## 2.2.0 - 2026-12-29

### Added

- **The log and the events of a store tell which version was opened, what was migrated and why something was refused**
  ([#1](https://github.com/davils-com/konfig/issues/1)).
  - `ConfigEvent.Opened` and `ConfigEvent.Written` have `version` and `migratedFrom`, logged as `konfig.version` and
    `konfig.migrated_from`.
  - `ConfigEvent.OpenFailed`, `WriteFailed` and `ReloadFailed` have `diagnostics` and `failure`. The log shows the code
    and the path of at most 16 findings in `konfig.findings`, their number in `konfig.finding_count`, and the failure of
    the storage in `konfig.failure`. It never shows a value or the message of a finding.
  - The README describes every record in its section "Logging".

### Changed

- **A change that validation or a policy rejects is now an event and a record**, `ConfigEvent.WriteFailed` with the
  outcome `Rejected`. Until now only the caller of `update`, `reset` or `downgrade` learned of it.
- A failure of the storage while a configuration is opened, written or reloaded is logged at the level Error instead of
  Warn. A rejection and a conflict stay at Warn.
- **Konfig builds on Kore 3.5.0, konfetti 2.1.2, kollect 3.1.0, knot 4.0.1, katalog 2.0.2, kaml 1.3.0, Kreate 5.12.2 and
  the pipeline of kotlin-workflow 2.2.0.** The JVM variants of every module now declare `org.gradle.jvm.version` 25, so
  Gradle refuses Konfig on an older JDK when it resolves the dependencies and not at run time.

### Fixed

- **`konfig-bom` manages the `-jvm` artifact of every module**, such as `com.davils:konfig-store-jvm`, so a Maven build
  that imports it needs no version of its own for them.

## 2.1.0 - 2026-12-19

### Added

- **Enforced scopes.** `ScopeBuilder.isEnforced` declares a scope whose values an administrator enforces: they win over
  every other scope, the environment and the overrides, whatever the order of the scopes is, and follow their texts
  while the configuration is open. `Config.isEnforced` tells whether a value is enforced, and an update or a reset of one
  is refused with `konfig.enforced`. A key the configuration does not know is an error in an enforced text whatever
  `onUnknown` says, so that a typing error never leaves a value unenforced. In `konfig-core` the layers have the role
  `LayerRole.Enforced`, and `ConfigOrigins.isEnforced` answers the same question.
- **A configuration can open degraded.** With `OpeningBuilder.isDegradedAllowed` a resource that is not valid, corrupt or
  newer no longer fails the opening: the configuration runs on its defaults and the scopes that are left, is marked
  `isDegraded`, writes nothing and takes the resource up again once it is valid. An enforced scope is never left out.
- **Directories outside the root are followed.** `inFiles` and `fileStorage` take `shared`, the directories of scopes
  whose resources are named with a scheme, such as `system://server.yaml`, and watch them next to the root. One that
  does not exist yet, or whose watch ended, is tried again every 30 seconds.

### Fixed

- **A read-only scope is never repaired.** `OnCorrupt.Reset`, `Restore` and `Quarantine` wrote to or moved aside a
  corrupt resource of a scope declared with `isReadOnly`; such a resource now fails the opening.

## 2.0.0 - 2026-12-15

### Added

- **`konfig-store` logs through kore-kheck.** `ConfigStoreBuilder.logger`, `Logger.None` by default, takes a `Logger`
  of `kore-kheck`; the store writes one record for every `ConfigEvent` to its child logger `store`, whether or not an
  event bus is set: openings, writes, reloads and restores at `Info`, failures, recoveries, refused snapshots and
  dropped changes at `Warn`, quarantines at `Error` and a close at `Debug`. A record has a constant message and the id
  of the definition, the kind of the storage and the names, numbers, causes and outcomes of its event as fields, never
  a value, a text or a secret. A logger that throws, even a cancellation, is contained and counted in the new gauge
  `konfig.logging_failures`; a disabled level costs one level check and allocates nothing. `konfig-core` and
  `konfig-catalog` do not log.
- **Kotlin/Native.** Every library module also builds for `linuxX64`, `macosArm64` and `mingwX64`, with the Kotlin/Native
  toolchain resolved through Kreate and verified by its signature. The common tests run on the native target of the
  host as well. `onDisk` of `konfig-store` lives in the source set the JVM and Kotlin/Native share, because katalog-local
  serves both, and its test runs there against a real temporary directory; WebAssembly, which has no local disk, still
  keeps its configurations on Web Storage or in memory. The class path floor of OpenTelemetry, 1.69.0, keeps the
  dependencies of the native toolchain on a current release, and Node.js for the Wasm tests moves to 24.22.1, verified
  against its published SHA-256 sums.

### Fixed

- **An exception without a name is named alike on every target.** On WebAssembly, Kotlin 2.5 gives an anonymous class
  the simple name `<no name provided>` instead of none, so a failed migration or validation said "failed with <no name
  provided>" there and `CatalogWriting.Failed` showed that placeholder. Both now say "an exception" and show no type,
  as on the JVM and Kotlin/Native, and the tests check the whole message on every target.

### Changed

- **Breaking: Konfig builds on Kore 3.4.1, konfetti 2.1.1, kollect 3.0.0, Knot 4.0.0, Katalog 2.0.0 and kaml 1.2.0**,
  which its modules pass on as API dependencies, and on Kotlin 2.5.0 with language version 2.5 and API version 2.4,
  Kreate 5.10.1 and Gradle 9.9.4. The version catalog is grouped after the layout of Kore, and the class path floor of
  Jackson moves to 2.23.1.
- **Breaking: a migration, a comment writer, a merge, a layer and a resolver step that throw a `CancellationException`
  fail as such instead of ending the caller.** Kore 3.0.0 removed `contained`; the foreign code that cannot suspend
  now runs through `isolated`, which turns a cancellation that this code throws into a failure, because a block that
  cannot suspend takes no part in the cancellation of a coroutine. A migration that throws one fails with
  `konfig.migration-failed` like any other failing migration.
- **Konfig takes part in local development with Kreate 5.10.1.** A build of Kore, Knot, Katalog, kaml, konfetti or
  kollect installed with `kreateLocalPublish` is substituted by the Kreate settings plugin, which the root build and
  `build-logic` apply, until `kreateLocalClean`; `kreate.local=false` is gone from `gradle.properties`. The one trust
  rule for unsigned `-local-SNAPSHOT` builds is removed by the pipeline, which moves to kotlin-workflow 2.0.3, before
  every CI build.
- **Sealed results are read with an exhaustive `when` instead of a cast.** No module reaches into an `Opening`, a
  `ResourceRead`, a `FileResult` or another sealed result with `(result as? Case)?.value` any more, so a new case of
  such a type is a compile error at every place that reads it instead of a silent `null`. The example of
  `configStore` handles every `Opening`.
- **Dependency verification reads signing keys from the committed keyring only.** Key servers are disabled in
  `gradle/verification-metadata.xml`, so no build fetches a key from the network.

## 1.1.0 - 2026-12-04

### Added

- `konfig-core`: values a control plane pushes. `ConfigLayers.json(definition, element, origin)` reads a JSON merge
  patch of RFC 7396 as one layer of the new role `LayerRole.Remote`, which a resolution applies after the texts and
  before the environment and overrides: members replace or merge into the values beneath, a `null` member removes
  one, and a list is replaced as a whole. The patch is held to the new `ConfigurationLimits.MAX_REMOTE_DEPTH` (16
  levels), `MAX_REMOTE_KEYS` (1024 members and items) and `MAX_REMOTE_BYTES` (64 KiB of keys and values in UTF-8)
  before any other work; a patch past a limit, one that is no object and one with a value YAML cannot represent is
  refused as a whole with one diagnostic, never truncated. With the static configuration as the `defaults` of
  `ConfigResolver`, `resolve(layers)` gives the dynamic value, and a rejected resolution leaves the caller its last
  good one.
- `konfig-core`: `ConfigOrigin.Remote(source, revision)` names the source and revision of a pushed patch, so that
  `ConfigOrigins.originOf` of a resolution, and what an application explains from it, show which values a control
  plane set.
- `konfig-core`: secrets are never dynamic. A resolution rejects a remote layer that sets a secret, in plain text or as
  a reference, with the new violation code `konfig.remote-secret` (`ConfigurationViolationCodes.REMOTE_SECRET`), and
  `ConfigDefinition.containsSecrets()` tells whether a model may hold a secret at all, counting a contextual or open
  polymorphic property as one, so that an application can refuse such a model for dynamic values.

### Changed

- `konfig-core` declares `kotlinx-serialization-json`, which it reached through `kaml-serialization` before, as an
  API dependency and requires `kotlinx.serialization.json` transitively in its Java module.

## 1.0.1 - 2026-12-02

### Changed

- Konfig is built on Katalog 1.1.0. `katalog-local` brings its native libraries of macOS and Windows to the runtime
  by itself and declares the module `com.davils.katalog.local`, so `konfig-store` no longer names the four
  `katalog-local-<platform>` artifacts and its `module-info` no longer suppresses `requires-automatic`. The store on the
  disk works on macOS and Windows as before.

## 1.0.0 - 2026-12-02

The first version of Konfig: the configuration of Knot 1.4.0, moved out of Knot into a library of its own, for the JVM
and WebAssembly, built on Katalog 1.0.0, Knot 2.0.0, kaml 1.1.1 and Kore 2.5.2 with Kreate 5.6.3.

### Added

- `konfig-core`: definitions of `@Serializable` models with versions and migrations, policies, layers, environment
  overrides, secret references and their resolvers, the schema of kaml-schema, validation, compatibility of two
  schemas, restart holding and the planner that writes texts with their comments, without any I/O.
- `konfig-store`: live `Config`s on files of Katalog, on key-value storage such as Web Storage and in memory, with
  crash-safe journaled writes, history, backup, rollback and downgrade, collections, watching, telemetry and shutdown.
  A store is set up in one line: `onDisk(application)` on the JVM keeps the configurations in the storage directories
  of the operating system and opens and closes the file system of Katalog itself, `inLocalStorage(prefix)` keeps them
  in the local storage of the browser and `inFiles(fileSystem)` on a file system of the application, with `config://`
  and `state://konfig/` as defaults. `openOrThrow` returns an open configuration or throws a `ConfigOpenException`
  that holds the result of the open.
- `konfig-catalog`: exported defaults, schemas and documentation, `index.json` and the `versions.lock` that freezes
  every released version, and the typed decision whether a new version may ship.
- `konfig-testing`: the migration, frozen-version and storage contracts, fakes of secret resolvers and key-value
  storage and fault-injecting storage.

### Changed

- **Everything that was named after Knot is named after Konfig.** Compared with `knot-configuration-*` 1.4.0 of Knot,
  the artifacts are `konfig-*`, the packages and Java modules `com.davils.konfig.*`, the event topic and the prefix of
  the meters and violation codes `konfig`, the prefix of the Web Locks of key-value storage `konfig:` instead of `knot:`,
  the schema keywords `x-konfig-secret`, `x-konfig-requires-restart` and
  `x-konfig-merge` instead of `x-knot-*`, and the file system is Katalog instead of `knot-filesystem`. An application
  that moves from Knot renames its imports and re-exports its catalog, whose schemas carry the new keywords.
