# Security Policy

## Supported Versions

Security fixes are released for the latest minor version of the current major release.

| Version | Supported |
|---------|-----------|
| 2.1.x   | Yes       |
| < 2.1   | No        |

## Reporting a Vulnerability

**Do not open a public issue for a security problem.**

Report it privately through GitHub's
[private vulnerability reporting](https://github.com/davils-com/konfig/security/advisories/new),
or by email to development@davils.com.

Please include:

- the affected Konfig version, module and target (JVM, Kotlin/Native on which platform, or Wasm in which runtime),
- a description of the impact — what an attacker gains,
- the steps to reproduce it, ideally as a minimal Kotlin snippet or test,
- any mitigation you are already aware of.

We acknowledge a report within three working days and agree on a disclosure date with you.

## Scope

Konfig is a library: it runs with the privileges of the application that uses it. It treats as untrusted every
configuration text, include, environment override, secret reference, stored journal, history manifest, catalog lock
and value a `ConfigStorage` or a `SecretResolver` returns, and what migrations, validators and observers of the
application do.

The following are **in scope**:

- a resolved secret of a configuration that appears in a written text, a history blob, a catalog file, a diagnostic, an
  event, a log record, `inspect` or a `toString`, or a secret reference that is resolved from the environment, an
  override or defaults,
- a configuration text, include, journal, manifest or catalog lock that makes Konfig use memory or CPU beyond
  `ConfigurationLimits`, `StoreLimits` or `CatalogLimits`, or throw where a typed result is promised,
- a configuration write that a crash leaves between its old and its new state after recovery, a recovery that rolls
  back a write it did not journal, a lock failure that is ignored, or a corrupt history manifest that deletes history,
- a migration that loses a key the `Keep` policy keeps, or a catalog that accepts an edited released version, a
  lowered version, a missing migration or a field that is no longer secret,
- a store or a catalog that touches storage outside the storage or the target the application handed it,
- untrusted text that reaches a message, an event, a log record or a `toString` unescaped, so it can forge log lines or
  control a terminal.

The following are **not** vulnerabilities in Konfig:

- a vulnerability in the JDK, Node.js, the browser, the Kotlin standard library, Kore, Knot, Katalog or kaml — report
  those to the respective project,
- a secret that an application keeps in Web Storage, which every script of the origin reads, including a configuration
  with a plaintext secret that `onPlaintextSecret = Allow` lets the store write there,
- what a `SecretResolver` of the application returns or where it reads it.

## Known Limitations

- The store writes several resources atomically only under the lock of its storage. On key-value storage in the
  browser that lock is a Web Lock; where Web Locks are missing, another tab is held off only by the compare-and-set of
  the generation head. Locks of `fileStorage` are as advisory as those of the file system of Katalog.
- A configuration on key-value storage keeps one key per value: comments and the order of keys of the text are not
  kept there.
- Migrations and validation of a configuration are code of the application: a migration that throws fails the open
  with a typed result, but a migration that loops or blocks is not stopped.
- The catalog checks a raised version for breaking changes only when the previous schema is available, and it does not
  lock against two exports at the same time; a failed export leaves the files written before the failure and keeps
  the old `versions.lock`.
- `@DavilsInternal` is a compile-time opt-in, not an access boundary. Kotlin `internal` is public in JVM bytecode:
  Java code and reflection reach internal declarations through their mangled names. On the module path the
  `module-info` of each module exports only packages with public API; on the class path every class is reachable.

## Verifying a Release

Releases are published to `https://repo.davils.com/releases` and signed with the release key of Davils
(`36F578E8AD2D4391E0FA6C18154C625FAD370063`), so a consumer can pin it as a `trusted-key` in its own
`gradle/verification-metadata.xml`. A release also carries a signed build provenance attestation made by the GitHub
Actions run that built it:

```bash
gh attestation verify konfig-store-jvm-2.1.0.jar --repo davils-com/konfig --signer-repo davils-com/kotlin-workflow
```

Snapshots in `https://repo.davils.com/snapshots` are neither signed nor attested and are not meant for production.
