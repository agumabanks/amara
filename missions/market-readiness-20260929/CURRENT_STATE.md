# Amara market readiness — current state

Checked 2026-09-29 on `sanaa-vps`, repository `/var/www/cards.sanaa.ug/Sanaa-Agent`.
Base commit: `60636b4` on `main`. The working tree was already heavily modified when this mission began. Do not reset, clean, or claim that the current tree is a reviewed release commit.

## What was proven in this session

- The integrated repository initially failed both `./gradlew test` and `./gradlew assembleRelease` while compiling untracked, unfinished Avatar Ads sources and `KeystoreVault.kt`. The files contained syntax errors, duplicate repository declarations, invalid static Context access, and simulated consent/preview behavior.
- All six prototype files were preserved at `archive/avatarads-unintegrated-20260929/`. They had no active Android manifest entry or production call site. After moving them out of `app/src/main`, `./gradlew :app:compileDebugKotlin` succeeded.
- `/opt/flutter/bin/flutter analyze` passed; `/opt/flutter/bin/flutter test` passed all 46 tests after the UI pass.
- `./gradlew :app:testDebugUnitTest --console=plain` succeeded. The aggregate `./gradlew test` reached and completed the debug suite, then its release-variant Robolectric run stalled for more than nine minutes with repeated database close warnings. It was terminated. The aggregate gate remains unverified.
- `./gradlew :app:compileReleaseKotlin` and `./gradlew :app:lintVitalRelease` succeeded after the archive move. This is not an APK or signed distribution proof.
- `git diff --check` passed.

## Publishing and device state

- YouTube Shorts: a repaired source-bound upload was independently observed on `@soko24-co`, raising the channel count from 49 to 50. Prior mission snapshot: 165 held, 166 pending, 1 uncertain, 28 verified. Automatic channel selection on the final reader build, queue classification, uncertain-item read-only reconciliation, restart/network/account-switch cases, signed upgrade/rollback and soak are pending. See `mission/youtube-production-readiness-20260928/`.
- WhatsApp groups: the latest qualified OPPO segment showed 371 unresolved earlier-dispatch recovery holds and 159 exact-navigation skips, with two verified group effects. These are work outcomes, not 530 failed sends. The typed reconciliation/navigation/backoff repair is in the dirty tree and passed compilation/debug tests here, but it has no live two-device qualification. See `mission/whatsapp-group-reliability-20260928/`.
- Device access: a fresh read-only ADB check found OPPO online at `192.168.1.65:37659` but Accessibility enabled, crashed and unbound. TPS at `192.168.1.66:5555` is enabled, bound and not crashed. No phone setting was changed. A later TPS story receipt was UNCERTAIN and must not be replayed. See `mission/accessibility-recovery-20260929/REPORT.md`.
- Commercial delivery: distribution signing, entitlement/billing for the proposed $20/month pairing, customer onboarding, support and rollback are not certified. `RELEASE.md` describes a key workflow but is not proof of a store-ready artifact.

## UI change in this session

`flutter_ui/lib/main.dart` and `flutter_ui/lib/screens/home/home_screen.dart` now use a quieter dark palette, stronger card and control hierarchy, an Amara presence orb, and clearer home copy. Home checks the live Accessibility binding, shows “Needs phone access” when unbound, and offers the Doctor recovery route. `flutter_ui/test/work_blockers_test.dart` asserts this alongside blocker visibility. All 46 Flutter tests and analysis passed after this change. No device screenshot or accessibility review has been completed.
