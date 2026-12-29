# AGENTS.md

Binding rules for every agent and every person working in this repository. Konfig is the configuration of Davils
applications: definitions of `@Serializable` models with versions and migrations, layers, environment overrides,
secrets, schema validation, live values and a crash-safe store on files, key-value storage or memory, and the catalog
that freezes every released version, for Kotlin on the JVM, on Kotlin/Native (`linuxX64`, `macosArm64`, `mingwX64`) and
on WebAssembly (`wasmJs`). It reports through events on [konfetti](https://github.com/davils-com/konfetti) topics,
meters, spans and health in [kollect](https://github.com/davils-com/kollect) and structured logs through `kore-kheck`,
the logging API of Kore that [kheck](https://github.com/davils-com/kheck) implements, is built on
[Katalog](https://github.com/davils-com/katalog), [Knot](https://github.com/davils-com/knot),
[kaml](https://github.com/davils-com/kaml) and [Kore](https://github.com/davils-com/kore), follows the rules of Kore and
is published under the Apache License 2.0, with security first.

## Repository

| Module | Artifact | Purpose |
|---|---|---|
| `konfig-core` | `com.davils:konfig-core` | Configuration without I/O: definitions of `@Serializable` models with versions and migrations, policies, layers, environment overrides, secret references and their resolvers, the schema of kaml-schema, validation, compatibility of two schemas, restart holding and the planner that writes texts with their comments |
| `konfig-store` | `com.davils:konfig-store` | The store: live `Config`s, the `ConfigStorage` SPI with files on a file system of Katalog, key-value storage such as Web Storage and memory, crash-safe journaled writes, history, backup, rollback and downgrade, collections, watching, telemetry and shutdown |
| `konfig-catalog` | `com.davils:konfig-catalog` | The catalog of an application: exported defaults, schemas and documentation, `index.json` and the `versions.lock` that freezes every released version, and the typed decision whether a new version may ship |
| `konfig-testing` | `com.davils:konfig-testing` | Test support: the migration contract, the frozen-version contract, the storage contract every `ConfigStorage` passes, fakes of secret resolvers and key-value storage and fault-injecting storage |
| `konfig-bom` | `com.davils:konfig-bom` | The bill of materials of every module and of its `-jvm` artifact for Maven; `konfigBomCheck` compares the POM with the modules |
| `build-logic` | - | One convention plugin per Kreate concern, composed by `konfig.serialization-library` for a library module, `konfig.bom` for the BOM and `konfig.root` for the root project; they hold nothing but `plugins { }` and `kreate { }` |

`konfig-core` builds on `kore-core`, `knot-environment`, `kotlinx-coroutines-core`, `kotlinx-serialization-core`,
`kotlinx-serialization-json`, `kaml-core`, `kaml-serialization`, `kaml-document` and `kaml-schema`; it does no I/O.
`konfig-store` builds on `-core`, `katalog-core`, `katalog-web`, `knot-shutdown`, `konfetti-core`, `kollect-core` and
`kore-kheck` and, on the JVM and Kotlin/Native, `katalog-local` for `onDisk`, `konfig-catalog` on `-core`,
`katalog-core` and, internally, `kotlinx-serialization-json`, and `konfig-testing` on `-core`, `-store`, `-catalog` and
`kore-testing`. Configuration is usable without a file system: the store takes any `ConfigStorage`, such as memory or
key-value storage.

The root package of a module is `com.davils.konfig.<module without konfig->`, such as `com.davils.konfig.store`. Its
Java module has the same name. Every library module declares it in `src/jvmMain/java/module-info.java` and exports only
packages with public API, never an `internal` package. `konfig-testing` has no `module-info.java`, because
`kore-testing` is an automatic module. `konfig-store` reads `com.davils.kore.kheck` through `com.davils.kollect.core`
and `com.davils.knot.shutdown`, which both require it transitively, and names it itself once `kore-kheck` ships a module
descriptor: `kore-kheck` 3.5.0 is an automatic module, and a `requires` of it would need a suppression. `katalog-local`
declares the module `com.davils.katalog.local` since Katalog 1.1.0 and brings its native libraries to the runtime by
itself, so `konfig-store` names neither a platform artifact nor a suppression.

Konfig uses Kore, Knot, Katalog and kaml wherever they have the building block: `ValidatingBuilder` and `@DavilsDsl`,
validation and violation codes, `Limits`, `SafeText`, `immutableList()`, `isolated` and `attempted` and `guard` of
Kore, the environment of `knot-environment`, the shutdown of `knot-shutdown`, the file system and Web Storage of
Katalog and the parser, documents, serialization and JSON Schema of kaml. Never write a second version of something
they have; what Konfig needs from them and they do not offer yet is added there.

Konfig is ported from the `kide-common-configuration` module of kide by way of `knot-configuration` of Knot. A module
is ported, not redesigned, but it follows every rule below and fixes every weakness it meets: names lose their `Kide`
prefix, public API gets KDoc, input is bounded, every message escapes what it shows and storage is touched only through
a `ConfigStorage` the application hands it.

## Targets

Every library module is Kotlin Multiplatform with the targets `jvm`, `linuxX64`, `macosArm64`, `mingwX64` and
`wasmJs`, like Kore and kollect. The Wasm tests run under Node.js; the published klib runs in the browser, in web
workers, under Deno and under Bun as well. The native tests run on the target of the host, so Linux covers `linuxX64`,
Windows `mingwX64` and the optional macOS runner of the pipeline `macosArm64`.

- Code lives in `src/commonMain/kotlin` unless it needs a platform. What needs the local disk of the JVM and of
  Kotlin/Native lives in `src/jvmAndNativeMain/kotlin`, the source set Kreate's `sharedSourceSets { jvmAndNative }`
  adds: `onDisk` of `konfig-store`, because `katalog-local` serves both and WebAssembly has no local disk.
- A platform difference hides behind an `internal expect fun` in `<Role>.kt` with its `actual` in `<Role>.wasmJs.kt`
  and in `<Role>.jvmAndNative.kt` or `<Role>.jvm.kt` and `<Role>.native.kt`. Konfig declares no `expect` or `actual`
  class: they are a Beta language feature.
- JavaScript interop is written with `js("...")` or `@JsFun` in `src/wasmJsMain/kotlin` only, behind a file-level
  `@file:OptIn(ExperimentalWasmJsInterop::class)`. Every access to Web Locks is guarded, so that it gives nothing
  instead of failing in a runtime that lacks it.

## Verify

```bash
./gradlew check
```

Nothing is done until it is green. `check` compiles with warnings as errors (Kotlin with progressive mode and extra
warnings, javac with `-Xlint:all -Werror`), runs Detekt with type resolution, the Kreate rule set and `allRules` over
the main and the test sources, the unit tests on the JVM, on Node.js and on the native target of the host, Kover
verification at 97 % of lines, branches and instructions, the API and semver check, the license header check, the
changelog check, every Trivy scan, the standards audit and the Kreate assurance gate, which blocks on every finding. The
gate reads OSV.dev and deps.dev and Trivy downloads its database, so `check` needs the network. The build runs on JDK
25; `gradle/gradle-daemon-jvm.properties` pins the daemon to it and toolchains are never downloaded.

Every configuration is locked strictly, so a local checkout substituted with `--include-build` is refused as
missing from the lock state. To try a change of Kore, Knot, Katalog, kaml, konfetti or kollect before its release,
run `./gradlew kreateLocalPublish` in that repository and build Konfig as usual: the Kreate settings plugin
substitutes the local build, announces it, deactivates locking for that build and refuses `--write-locks` and
`--write-verification-metadata`; `./gradlew kreateLocalClean` ends it. Nothing local reaches a commit, and the
change is still released there first, before Konfig moves to that release.

## Code rules

Enforced by Detekt with the Kreate rule set, the `libraries` rule set, `allRules` and warnings as errors, without a
baseline, for main and test sources alike. Build scripts and `build-logic` follow the same rules, although Detekt does
not analyse them.

- **License header first.** Every `.kt`, `.kts`, `.java`, `.properties` and YAML file starts with the Apache 2.0
  header, byte for byte as in the existing files; only the files Gradle generates in `gradle/` are exempt.
  `kreateLicenseHeaderCheck` and Detekt enforce it.
- **No comments.** No `//`, no `/* */` other than the license header. Names, types and tests carry the intent.
- **KDoc on public API only**, with `@param`, `@return`, `@throws` and `@since`, and never on internal or private
  declarations; protected members of public open or abstract classes are API and get KDoc. A new declaration gets
  the version it first ships in; existing `@since` values never change. KDoc states what a caller must know:
  behaviour on invalid input, the limits that apply, thread safety, the targets it exists on and every security
  consideration.
- **No `else`.** Return early; a `when` over a sealed type or an enum is exhaustive without `else ->`. At most two
  `return` statements per function.
- **At most two chained calls.** Name intermediate results and computed conditions.
- **Named arguments** wherever a call passes two or more values of which the meaning is not obvious from the call.
- **One top-level type per file**, named after it; a file of functions is named after its role.
- **No package for a single file.** A subpackage holds at least two files. A file that would stand alone in a
  package lives in the parent package instead. Exceptions are the root package of a module and an `internal` package.
- **No `!!`, no `lateinit`.** Model absence as a type or return early.
- **Explicit API.** Everything is `internal` unless a consumer needs it. A type only Konfig creates, such as a
  resolution, a report or a registration, has an `internal` constructor.
- **Names.** No type, file, function or property carries the name of the library or of kide as a prefix: `Config`,
  never `KonfigConfig` or `KideConfig`. The package says where a declaration comes from. The only prefix is `Davils` on
  the annotations of Kore. The ids of the Gradle plugins in `build-logic` keep their `konfig.` prefix.
- **`@DavilsInternal`** API of Kore is used only through a local or file-level `@OptIn(DavilsInternal::class)`, and
  every such use is listed under [Kore internals](#kore-internals).
- **Immutable values.** Public types are immutable; public collections are copied with `immutableList()`,
  `immutableSet()` or `immutableMap()` of Kore, never stored from `toList()` or `+`. `immutableSet()` keeps no order:
  what is shown in order is sorted first.
- **No public `data class`.** It freezes `copy` and `componentN` into the binary API. Write a regular class with
  `equals`, `hashCode` and `toString`, its values declared in the constructor; `value class` stays allowed.
- **Explicit return types** on public functions with an expression body or a result; a block body that returns
  nothing omits `: Unit`, which the compiler rejects as redundant.
- **Kotlin first**, Java only where Kotlin offers no equivalent, and only in `jvmMain`. Suspending calls are the
  primary API and configuration is a DSL of `ValidatingBuilder`s. Experimental Kotlin API is allowed only through a
  local `@OptIn` and never appears in a public signature.
- **Nothing global.** No mutable singletons, no static configuration and no threads or timers of the library's own. A
  store has no effect outside it; its work runs in children of the scope the caller hands it, and Konfig never chooses
  a dispatcher of its own.
- **Logging through kore-kheck only.** A store logs to the `Logger` of `kore-kheck` set in `ConfigStoreBuilder.logger`,
  which defaults to `Logger.None`. `konfig-core` and `konfig-catalog` never log: core does no I/O and hands every
  finding back as a typed diagnostic, and the catalog is a build tool that returns typed results.
  - `kore-kheck` is the one logging dependency of Konfig. Konfig never depends on `kheck-core` or `kheck-testing`, not
    even in tests: kheck depends on Konfig. Tests use the `RecordingLogger` fixture of their module.
  - The internal classes of `internal/log` of `konfig-store`, `StoreLog` and `LogWriter`, are the only callers of the
    logger. They make the child logger `store` once per store.
  - A store writes exactly one record for every `ConfigEvent`, in `StoreTelemetry.emit`, whether or not an event bus
    is set, so the log and the events never drift apart. A new event gets its level, message and fields in `StoreLog`,
    whose exhaustive `when`s refuse to compile without them, and a test of them in `StoreLogTest`.
  - Every call goes through the inline `log` of `kore-kheck`, so a disabled level never builds a record, and runs
    inside `writer.write`, which contains every failure of the logger, a cancellation included, and counts it in the
    gauge `konfig.logging_failures`. The logger never runs under a `guard` of Konfig.
  - Messages are constant sentences and never interpolated. Field keys come from `LogKeys.kt` and start with
    `konfig.`; enums are written by name. A record holds what its event holds, the id of the definition, the kind of
    the storage, names of resources and snapshots, numbers, causes and outcomes, and never a value, a text or a secret.
    A finding is logged as its code and its pointer only: its message may come from the validation of the application
    and show a value. A pointer shows the keys of maps and unknown keys, which are never secrets. A failure of the storage is an error, a rejection and a conflict are warnings.
  - `LoggingCostTest` keeps the disabled path to one level check per record and free of allocations, and the secret
    property test of `SecretsTest` reads every record.

  Telemetry runs as well through the events on the topic `konfig`, the meters, spans and health of kollect and the
  flows and reports of each store.

## Security rules

Every configuration text, include, environment override, secret reference, stored journal, history manifest, catalog
lock and value a `ConfigStorage` or a `SecretResolver` returns may come from an attacker, as may everything a caller
declares. Konfig is built so that a mistake of a caller fails closed.

- **Limits before work.** Every entry point checks its input against `Limits` of Kore or a limit object of its
  module, such as `ConfigurationLimits`, `StoreLimits` or `CatalogLimits`, before it does work that grows with the
  input. A declaration beyond a limit is not kept but reported once; nothing is truncated silently. A new limit goes
  into the limit object of its module, never into a private constant.
- **No input decides the complexity.** Grammars are written by hand or as `NameRule`s of Kore, never as regular
  expressions. Maps keyed by input are bounded by a limit, and includes, expansions and merges are bounded in depth and
  size.
- **Escape untrusted text exactly once, at the sink.** Whatever shows text that may come from input, such as an
  exception message, a diagnostic or a `toString`, writes it through `SafeText` of Kore. Events show names, numbers and
  simple type names only.
- **No raw input in exceptions.** Messages are constant text plus escaped, bounded fields; a refused name is reported
  without the name.
- **Configuration touches storage only through a `ConfigStorage` the application hands it.** `konfig-core` does no
  I/O; the store reads and writes only the resources, keys and state area of its storage, and the catalog only the
  target the application names. Every read is bounded before it happens, every write of several resources runs under
  the lock of the storage with a write-ahead journal, and recovery rolls back only what matches the journal; anything
  else is a conflict, never a blind overwrite. A failed lock, a corrupt file and an unknown newer version fail closed,
  and a corrupt manifest is set aside, never deleted with its history.
- **Secrets never leave their field.** A `Secret` is masked in every `toString`, diagnostic, event, `inspect` and
  schema; a reference such as `${env:NAME}` is trusted only from a text, never from the environment, an override or
  defaults, and only on a secret field. A resolved value never reaches a written text, a history blob or the catalog:
  the planner writes the unresolved tree. Every sink has a property test that no resolved value appears.
- **Released versions are frozen.** The `versions.lock` of the catalog records every released version of a
  definition; a schema change that is not Compatible needs a raised version and a migration that passes the migration
  contract of `konfig-testing`. A field that stops being secret is always Breaking.
- **Foreign code is contained.** Migrations, validators, resolvers and observers of the application run inside
  `isolated` of Kore when they cannot suspend and inside `attempted` when they can. What they throw, a cancellation of
  their own included, is counted and reported as a typed result, never rethrown into the store. Fatal errors pass
  through.
- **Every wait is bounded.** Every lock of a storage has a timeout, and every call of a `SecretResolver` a budget.
- **Hide what Java must not reach.** Kotlin's `internal` is `public` in the bytecode, so a Java caller on the module
  path reaches every internal class of an exported package. A class whose misuse weakens a guarantee lives in an
  `internal` package that `module-info.java` does not export.
- **Secure randomness only.** No `java.util.Random`, `kotlin.random.Random` or `ThreadLocalRandom`; ids come from Kore.
- **Every sink has an injection test.** A renderer is tested with `HostileFragments` and `isSafeToShow` of
  `kore-testing`; a sensitive value has a property test that it appears nowhere, and every limit has a test at the
  limit and one past it.

## Tests

- Kotest `FunSpec` only, Kotest assertions only, no mocking library. Shared test support lives in `konfig-testing`,
  never in main code. Every `ConfigStorage` passes the storage contract of `konfig-testing` and every definition with
  migrations its migration contract; a fake of an internal seam of a module stays in the tests of that module.
- One `context` per behaviour or function; test names read as sentences.
- Tests live in `src/commonUnitTest/kotlin`, which runs on every target, in the package of the code they test. A test
  that needs the local disk lives in `src/jvmAndNativeUnitTest/kotlin` and one that needs the JVM, such as
  `LoggingCostTest`, in `src/jvmUnitTest/kotlin`; a test of common code stays common wherever it can.
  `src/test` is rejected by the build. A `fixture` folder holds at least two files.
- Time is virtual: stores take the clock and the time source of the test scheduler of Kotest
  (`coroutineTestScope = true`).
- Property tests with adversarial generators for every parser and every security invariant.
- Every change ships with its tests; a fixed weakness ships with a test that would have caught it.

## Build

- A library module applies exactly one plugin, `id("konfig.serialization-library")`, and declares nothing but its
  description and its dependencies, through the configurations of the source sets such as `commonMainApi`; the BOM
  applies `id("konfig.bom")` and declares a constraint for every library module. `kore-testing` reaches every test
  suite through `konfig.testing`. Detekt, Kover, Kotest, Trivy, the compiler and publishing are configured only in
  `build-logic`, through Kreate.
- `build-logic` holds no Kotlin classes, no tasks of its own and no Gradle API calls beyond reading the version
  catalog, with one exception: `BomCheck`, the task behind `konfigBomCheck`. What Kreate cannot express yet is added to
  Kreate, never programmed here.
- Every plugin in `build-logic` configures one Kreate concern and applies `konfig.base`:

  | Plugin | Configures |
  |---|---|
  | `konfig.base` | The Kreate plugin, the group and the version |
  | `konfig.dependency-locking` | Strict locking of every configuration |
  | `konfig.git-hooks` | The Git hooks |
  | `konfig.trivy` | Every Trivy scan |
  | `konfig.assurance` | The assurance gate, its members and its `ignore` rules |
  | `konfig.standards` | The standards Konfig follows, reviewed in `standards.lock` |
  | `konfig.platform` | The JDK, the Kotlin compiler, the JVM, native and Wasm targets, the shared source sets and the Java module name |
  | `konfig.web-tools` | Node.js and Yarn for the Wasm target, from the repositories of the settings |
  | `konfig.testing` | Kotest, the test suites and `kore-testing` |
  | `konfig.detekt` | Detekt and its reports |
  | `konfig.coverage` | Kover and its verification |
  | `konfig.api-validation` | The API dump and the semver check |
  | `konfig.docs` | Dokka |
  | `konfig.publish` | The POM, the release guard and the Davils repository |
  | `konfig.archives` | The legal files and the manifest of every archive |
  | `konfig.tool-classpaths` | The version floors on the class paths of the build tools |
  | `konfig.changelog` | The changelog check |
  | `konfig.license-header` | The license header check |
  | `konfig.bom` | The Java platform of the BOM and its publication |
  | `konfig.serialization` | The kotlinx.serialization compiler plugin |
  | `konfig.serialization-library` | `konfig.kotlin-library` with `konfig.serialization` |

  `konfig.kotlin-library` composes them for a module and adds only the class paths the assurance gate reads;
  `konfig.root` composes them for the root project. A new concern gets a plugin of its own, never a block in a
  composing plugin.
- A new module is added to `settings.gradle.kts`, to the members of `konfig.assurance`, to the constraints of
  `konfig-bom` and to `.github/kotlin-workflow.yml`: its reproducible tasks and artifacts, `publish.tasks`,
  `release.publications.list` and `attest.subjects`. A module missing from the release list is silently left out of
  a release.
- Dependencies are declared in `gradle/libs.versions.toml`. Libraries of JetBrains, Kore, Knot, Katalog, kaml,
  konfetti and kollect may be added when they are needed, and `kore-kheck` is the one logging dependency; every other
  dependency needs the approval of a maintainer.
- Only `repo.davils.com` serves `com.davils` and its subgroups, through `exclusiveContent`. Everything else comes
  from Maven Central, except the Gradle plugins `kotlin-dsl`, `kotlinx-benchmark-plugin` and
  `kotest-framework-plugin-gradle`, which only the Gradle Plugin Portal has, and Node.js and Yarn, which come from
  `nodejs.org` and the GitHub releases of Yarn. `gradle/verification-metadata.xml` names the Node.js archive of every
  platform the pipeline runs on. Nothing is ever resolved from `mavenLocal()`; a local build installed by
  `kreateLocalPublish` comes only through the repository the Kreate settings plugin declares, and only while local
  mode is on, never in CI.
- After a dependency changes, refresh the locks and the verification metadata in one run and review what changed:

  ```bash
  ./gradlew kreateResolveAndLockAll :build-logic:dependencies --write-locks --write-verification-metadata pgp,sha256 --export-keys --no-configuration-cache
  ```

- Konfig builds only with released versions of Kreate, Kore, Knot, Katalog, kaml, konfetti and kollect.
  `gradle/verification-metadata.xml` trusts `com.davils` artifacts only by the signature of the Davils release key
  `36F578E8AD2D4391E0FA6C18154C625FAD370063`; a snapshot is never put into the catalog. The one exception for unsigned
  builds is the exact trust rule of Kreate for `-local-SNAPSHOT` builds, which the pipeline removes before every CI
  build; no other trust rule for unsigned or snapshot artifacts is ever added.
- A finding of the assurance gate that is a known, harmless property of a dependency gets an `ignore` rule in
  `build-logic/src/main/kotlin/konfig.assurance.gradle.kts`, with a reason, the exact module and an expiry date no more
  than six months ahead. CRITICAL and HIGH findings can never be ignored.
- Every standard Konfig follows is declared in `build-logic/src/main/kotlin/konfig.standards.gradle.kts` and reviewed
  with `./gradlew kreateStandardsReview --standard=<id> --note="..."`. Only standards with stable, structured sources
  are tracked, such as RFCs and Unicode. YAML, JSON Schema and Web Storage are followed through kaml and Katalog,
  which declare them.

## Kore internals

Konfig opts into these `@DavilsInternal` declarations of Kore; Kore changes them only in a major version:
`SafeText.text`, `SafeText.quoted`, `SafeText.isSafe`, `SafeText.REDACTED`, `immutableList`, `immutableSet`,
`immutableMap`, `guard`, `OrderedMap`, `OrderedSet` and `DavilsPlatformBinding`. A new use is added here and to the
table of Kore's `AGENTS.md`.

## Public API

The `api/*.api` dumps are the contract. `kreateApiCheck` fails on every unrecorded change and `kreateApiSemverCheck`
on a version that does not match it. A deliberate change is recorded with `./gradlew kreateApiDump` and gets a
`CHANGELOG.md` entry. A breaking change needs a major version and a commit marked as breaking. Deprecate before
removing: `@Deprecated` with a `ReplaceWith`, for at least one minor release. Every module carries the same version.
The event topic, the meter names, the schema keywords, the layout of stored state and the values of the violation
codes never change once released.

## Releases

The version lives in `gradle.properties` and nowhere else; `kreateReleaseGuard`, which runs before every
publication, refuses a build whose resolved version differs from it, so no environment variable can change what is
published. Every build without a release tag is a `-SNAPSHOT`. A release is a tag without a `v`, such as `1.0.0`,
that equals that version, sits on a commit of `main` and is built without any snapshot tooling; the guard refuses
every other combination before anything is published. Snapshots go to `https://repo.davils.com/snapshots`, releases
to `https://repo.davils.com/releases`, and never to Maven Central. The pipeline publishes with
`publishAllPublicationsToDavilsRepository` and `--no-configuration-cache`, with the credentials in
`DAVILS_MAVEN_NAME` and `DAVILS_MAVEN_SECRET`, as kotlin-workflow hands them to Gradle, and the signing key in
`ORG_GRADLE_PROJECT_signingInMemoryKey`, `…KeyId` and `…KeyPassword`; a release without a signing key fails. The
GitHub release is titled with a `v`, such as `v1.0.0`, and carries the section of `CHANGELOG.md` as its notes. A
release of Konfig needs released versions of Kore, Knot, Katalog, kaml, konfetti and kollect.

## Git

Work on `develop`, release from `main`. Conventional Commits in English with the module as scope, such as
`feat(store): ...`, `fix(core): ...` or `build: ...`. Small commits, one concern each. Commit only when asked. No
`Co-Authored-By` trailer and no other attribution to tools or AI assistants.
