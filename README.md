# Amara

Amara combines a Kotlin Android app, a Flutter interface, native C++ helpers and backend components. Start new development from `main`.

## Source history

The Android, Flutter, backend and Gradle sources on this branch were brought together from validated build **554** (version **0.10.533**). The version here describes the integration point. Check [app/build.gradle](app/build.gradle) for the current version.

| Git reference | Purpose |
| --- | --- |
| [source/build-554](https://github.com/agumabanks/amara/tree/source/build-554) | Original validated source at `b07387032fe4`, including its development history |
| [archive/workspace-250-20261227](https://github.com/agumabanks/amara/tree/archive/workspace-250-20261227) | Earlier workspace with unfinished fleet commands, commercial evidence, promotion previews and delivery reports |

The older work is available for comparison. Check each feature against current behavior and tests before porting it. Historical mission reports describe the builds they recorded. They may refer to a different source tree or files retained only on the development server.

## Development

Use the [toolchain versions](docs/TOOLCHAIN.json) and the committed Flutter lockfile. On the development VPS, generate Flutter project files before running Gradle.

```bash
(cd flutter_ui && flutter pub get && flutter analyze && flutter test)
./gradlew :app:testDebugUnitTest
```

For release validation, follow the [source instructions](docs/CANONICAL_SOURCE_INSTRUCTIONS.md) and [signing guidance](RELEASE.md). Run `bash scripts/release/validate.sh` from a clean, committed checkout on the configured VPS. Keep validation outputs outside the repository. Verify the exact candidate before any authorized installation. A source update alone does not install an APK.

## Local files

Keep private device evidence, credentials, signing keys and review links outside Git. The renderer tests use checked-in fixtures under `artifacts/`. Preserve them when cleaning up.

After builds finish, preview disposable build caches with `bash scripts/clean-workspace.sh`. Add `--apply` to remove the listed caches. APKs, mappings, reports and Flutter project setup stay in place.
