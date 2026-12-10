# YouTube Shorts repair — 28 September 2026

## Root cause
The live YouTube upload screen and channel page identify Soko 24 (`@soko24-co`), with 49 videos. Amara was configured for `@sanaasanaa1774`; the exact-channel check correctly prevented uploads. The destination was corrected through Amara Settings after the owner requested proceeding.

At the latest pre-recovery snapshot, the durable queue contained 326 held, 1 uncertain and 27 verified entries. No pending entry remained. Earlier journal evidence also records source exports failing because the matching TikTok caption was not found among recent profile posts.

## Repair
Added an owner-operated “Recover prepared Shorts” action to YouTube settings. Recovery requires the current signed shop, a VERIFIED source TikTok receipt, a matching saved-export SHA-256, no prior dispatched YouTube receipt and no owner-closed source task. Only explicitly proven pre-dispatch preparation failures with a closed editor can return from HELD to PENDING. VERIFIED and UNCERTAIN rows remain immutable. Missing-source and missing-media failures remain held.

Recovered work receives a distinct attempt suffix under the original source identity. All existing channel, soundtrack, shop, visibility, audience, publication-ledger, daily-cap and cadence checks still run. The configured cadence remains one hour, maximum 11 per day.

## Validation
25 focused Android tests passed across six suites, including recovery exclusion and repeat-request cases. Flutter analysis of the changed settings screen found no issues. Full Flutter-integrated release build and lintVital passed in 8m 40s.

The working tree contains unrelated unfinished avatar-ad/KeystoreVault code that prevents an integrated root build. The deployable build uses the existing `/tmp/amara-device-fix-20260928` device-build snapshot plus the exact Shorts patch, isolated at `/tmp/amara-shorts-fix-20260928`. Those unrelated unfinished sources were not included or changed.

APK: version 0.10.81 (94), SHA-256 `547f2d8c56d115ab177b0ac814435f94d8244d23e9c23dd2f0108336d6208e9a`.
Signing certificate SHA-256 `83a1760330649b8de634583dde0a3ec853751fcdddea41fbf2cf026315960729` matches the previously installed device identity. Both the native recovery method and Flutter UI label were verified inside the built APK.

## Live result
Deployment and post-recovery publication verification in progress.

### Automatic channel selection and recovery
Recovered 161 held entries with verified retained exports; resulting queue 165 held, 161 pending, 1 uncertain, 27 verified. Recovery confirmed on the app UI.

Added “Use the signed-in YouTube channel”: opens YouTube’s You tab, requires owner-account controls, exactly one valid handle, and two consecutive matching reads before saving. An ambiguous/recommended-channel surface or unfinished editor cannot change the destination. The upload-time exact-channel guard remains.

Final build 0.10.82 (95): 24 focused tests passed; full release build including lintVital passed in 6m 29s. Flutter analysis clean. APK SHA-256 `8630afb9bf353f644726a928b170e5892eae9cffc631621cb122265252cec459`.

### Publication confirmed
On 2026-09-28 at 16:56:18 UTC / 19:56:18 Kampala, a recovered Short passed channel, title, description, audience, visibility and dispatch stages and returned DONE. Queue changed to 165 held, 161 pending, 1 uncertain, 28 verified (one new source had arrived after recovery). Independent navigation to `@soko24-co` confirmed **50 videos**, increased from the captured 49-video baseline.

The live YouTube account page uses “Accounts”, “View channel” and “Your videos”, rather than the older “Switch account” wording. Reader recognition updated for that observed owner-only layout; pending final deployment of build 96.

### Build 96 validation
Build 0.10.83 (96) passed 24 focused tests and full release/lintVital in 5m 43s. SHA-256 `cd643b12837ceabd95a963b296b6f967d8292e29b4d99ab3c1407558fbf931bb`. Includes the observed Accounts/View channel/Your videos owner-surface parser.
