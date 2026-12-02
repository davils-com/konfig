# Third-Party Material

No published artifact of Konfig contains third-party code. Konfig is ported from the `kide-common-configuration`
module of kide, which reached it through `knot-configuration` of [Knot](https://github.com/davils-com/knot), Copyright
Davils, and builds on [Knot](https://github.com/davils-com/knot), [Katalog](https://github.com/davils-com/katalog),
[Kore](https://github.com/davils-com/kore), [kaml](https://github.com/davils-com/kaml),
[konfetti](https://github.com/davils-com/konfetti) and [kollect](https://github.com/davils-com/kollect), Copyright 2026
Davils, under the same Apache License 2.0, and on [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines)
and [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization), Copyright JetBrains s.r.o., under the
Apache License 2.0.

The build and the tests depend on libraries under their own licenses; `gradle/verification-metadata.xml` records
each of them, and the Trivy license scan of `./gradlew check` checks them.
