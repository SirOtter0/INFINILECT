# Contributing to INFINILECT

Use the [issue forms](https://github.com/SirOtter0/INFINILECT/issues/new/choose) to discuss bugs and proposals. v0.1.1 is waiting for physical acceptance and its candidates are frozen. New work belongs to 0.2.0 ([versions](docs/releases/VERSIONING.md)). Discuss larger changes against the [roadmap](ROADMAP.md). Report vulnerabilities through the [private security process](SECURITY.md).

Use JDK 21, the checked-in wrapper and the Android SDK listed in [README](README.md). Run the relevant tests with strict dependency verification and list commands, results and any checks still pending in your pull request.

~~~sh
./gradlew --dependency-verification strict :core:jvmTest :app:desktopTest
./gradlew --dependency-verification strict :core:testAndroidHostTest :app:testAndroidHostTest
~~~

Keep core free of UI, transport, platform APIs and reader engines. Use small synthetic or authorized fixtures and keep live provider requests outside deterministic tests. Preserve attribution, review any new dependency and update the third-party notices when licenses change. Follow the [distribution review procedure](docs/releases/V0_1_1_DISTRIBUTION.md#reviewing-changes) for runtime, JDK and notice changes. Changes in production code also change the reviewed hashes of the compiled files. Propose and justify them with the [reference procedure](docs/releases/BUILD.md#review-compiled-outputs), never by copying them from a failed run. Keep the English, Spanish and Catalan READMEs aligned.

Respect the [code of conduct](CODE_OF_CONDUCT.md). Contributions are licensed under GPL-3.0-or-later. Contributors retain copyright in their work and can use SPDX identifiers on original source files. The project requires neither a CLA nor copyright assignment. [License](LICENSE) · [Third-party notices](THIRD_PARTY_NOTICES.md)
