# Validation scope

The full shared workspace compilation was attempted first and failed. The log contains unfinished `core/KeystoreVault.kt` compiler errors plus a shared incremental compiler output race. Avatar Ads code was not edited, per the owner. A partial compiler pass is not a test-suite pass.

To avoid colliding with the other agent's build, source was copied into `/tmp/amara-wa-review-20260928`. Only that temporary copy's Gradle configuration changes:

- Exclude `**/avatarads/**` and `**/KeystoreVault.kt` from Kotlin compilation.
- Replace the Flutter project dependency with the already cached matching Flutter embedding JAR. This validates native sources/tests, not Flutter integration or release packaging.
- Copy existing side-effect boundary violation fixtures into the isolated directory.
- Keep production Kotlin and test files byte-for-byte equal to the WhatsApp candidate; record hashes in `tested-source-manifest.json`.

Earlier isolated attempts exposed real test compilation problems, which were corrected. A subsequent completed run had 192 tests, 191 passing and one failure because the isolated copy initially lacked the boundary fixture directory; the fixture was restored. No assertion was weakened to hide it. Later runs supersede this checkpoint.

Final command:

```sh
./gradlew -p /tmp/amara-wa-review-20260928 :app:testDebugUnitTest \
  --tests '*Group*' --tests '*WhatsApp*' --tests '*WorkBlockers*' \
  --tests '*AutonomousWorkIntegrationTest*' --tests '*SideEffect*' \
  --tests '*MorningBroadcastTruth*' --console=plain -Pkotlin.incremental=false
```

The side-effect boundary shell check passed across 246 Kotlin source files. `git diff --check` passed. Full release build, integrated Flutter verification, APK installation, and live W1/W2 canaries have not passed in this review. Both-device delivery/soak acceptance is explicitly open in `acceptance-register.json`.

The tested changes preserve terminal receipts and use no database migration. Reconciliation storage is additive SharedPreferences; diagnostic fields now represent unobserved values as null/UNKNOWN. Existing same-name legacy receipts remain conservative holds. Rollback must retain all newly generated receipts and settings; never replace current databases with an old snapshot to undo code changes.

## Final focused regression result

Native isolated build and focused suite passed: **243 tests across 42 suites; 0 failures, 0 errors, 0 skipped**. See `test-results.json` and `wa-review-final-validation.log`. This includes the new morning-path, reconciliation immutability, SQL count, scheduling, persisted backoff, diagnostic bounds and alert regressions. It is not an integrated release build or a live delivery certificate.

The evidence-redaction negative fixtures passed (three planted leaks rejected). A separate secret-shape scan of all 12 review artifacts present at the time found zero matches. Raw device dumps were not included in these artifacts. This mechanical scan does not assert semantic anonymization of historical mission prose.

## Lint result

`:app:lintDebug` completed and failed with **286 errors and 200 warnings** across the project. See `lint-summary.json` and `lint-results-debug.txt`. This is not a clean lint result; no baseline comparison was run, so the whole count is not attributed to the WhatsApp patch. The integrated release remains blocked.
