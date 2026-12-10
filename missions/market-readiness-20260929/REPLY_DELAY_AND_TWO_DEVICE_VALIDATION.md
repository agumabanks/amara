# Reply wait, production health sync and two-device validation

Date: 2026-09-29, Africa/Kampala. The source checkout is `/var/www/cards.sanaa.ug/Sanaa-Agent` on `sanaa-vps`, HEAD `60636b4`, with a large pre-existing dirty tree. Preserve it. No Git commit or PR was created.

## Implemented

- WhatsApp Autopilot now exposes **Reply wait** choices **Now (0 seconds), 30 seconds, 1 minute**. The safe default is 30 seconds. New inbound customer work is not eligible until that window elapses; manager commands and missed calls bypass it. The setting persists through the Android/Flutter bridge. Existing queued work retains its original eligibility time.
- Amara checks the exact WhatsApp conversation for a newer outgoing owner reply when the work opens, after Groq drafts, and again inside side-effect preflight immediately before dispatch. If the owner answered or the route is no longer exact, Amara holds the send. This is best-effort UI evidence, not a guarantee against a simultaneous human tap or an unsupported WhatsApp layout. At zero seconds, work is eligible immediately, but phone state, shop permissions, network and model latency still apply.
- Persona instructions now request a warm, capable young-adult marketing voice without inventing an age or falsely claiming Amara is human.
- OpenCode LongCat 2.5 Preview implemented the initial Flutter control; the primary agent reviewed wording/default, integrated Android timing and send checks, and added tests.
- Production Cards heartbeat-history migration `2026_09_29_000001_add_heartbeat_sample_identity.php` was applied in batch 32. The live controller/model now advertise `heartbeat_history_version=1` only when the column exists, accept idempotent device-scoped sample IDs, preserve original observation times, and echo IDs. Existing Soko catalogue pagination in the live controller was preserved. A restrictive backup of the original controller/model is at `/var/backups/amara/heartbeat-history-20260929/`. PHP syntax, migration dry run, migration status and schema check passed. At the last read, 11 historical samples had synced; no raw customer data was printed.

## Verification and installed build

- Android `:app:testDebugUnitTest`, `:app:compileReleaseKotlin`, `:app:assembleDebug`, and `git diff --check` passed after the final send-boundary change (4m 10s). Flutter analysis passed, all 46 existing tests passed, and the new reply-wait widget test passed. New Android timing and settings persistence tests passed in the full suite.
- Final **debug**, not release-signed, APK: `app/build/outputs/apk/debug/app-debug.apk`, version 0.10.84/code 97, SHA-256 `61e343f0bc9e6bbcd43f11f79f0e9db017435f888f1cb80789df23e205300e55`. APK contains paired Flutter/native libraries for `armeabi-v7a`, `arm64-v8a`, `x86_64`.
- This exact APK installed as a data-preserving update on OPPO `CPH1933` and TPS `TPS450M` via wireless ADB. Both reported code 97 after install; Accessibility was bound, crashed-services set empty, and AgentService foreground. No new fatal AndroidRuntime crash appeared in the sampled post-install logs. OPPO UI displayed the three Reply wait choices with 30 seconds selected.
- TPS autonomously completed one TikTok post after the update. Its device journal recorded `post_tiktok` CLAIMED → ACTING → VERIFICATION_PENDING → VERIFIED and a completed posting task at about 23:19 Kampala time. This was observed, not manually replayed. An earlier uncertain TPS story remains untouched.

## Observed blockers; do not claim unattended paid-client readiness

- OPPO diagnostic export: 47 discovered groups, 17 with reply enabled and 17 with promotion enabled, 25 paused, 14 with unresolved effects. Reasons include 10 destinations not found, 1 ambiguous, 2 dispatch uncertain and 15 reconciliation unresolved. Group readiness remained UNKNOWN without a controlled target/account send test. Do not bulk-clear or replay unresolved effects.
- OPPO had 20 WhatsApp inbound replies in NEEDS_REVIEW; 19 were origin-conversation verification failures. The new delay does not solve those historical identity failures. No live customer reply or controlled owner-takeover timing test was performed in this continuation.
- TPS group diagnostic export found zero discovered groups and WhatsApp autopilot OFF. Its WhatsApp installation does not establish account registration or authorization. Do not turn it on solely for testing without identifying a permitted chat/group.
- OPPO TikTok comment discovery failed UI verification and a later ad preparation found no acceptable headline among checked listings. These are observed blockers, not a verified fix. YouTube Shorts was not published in this continuation.
- Release signing environment variables `KEYSTORE_PASS` and `KEY_PASS` are absent in the SSH shell. No signed release or Play-ready artifact was produced. Android `specialUse` foreground-service declaration still needs Play acceptance and Android 15+ real-device qualification. A 24-hour/seven-day soak, billing/entitlement and controlled WhatsApp/YouTube/TikTok matrix are still open.

## Next safe steps

1. Obtain a designated controlled WhatsApp direct chat and permitted group for live tests. Test 0/30/60 seconds, owner answers during the window, owner answers while Groq is drafting, manager consultation, dedupe, process restart, and no-reply on ambiguous origins. Keep all customer and uncertain historical work untouched.
2. Investigate OPPO origin verification with an approved fresh inbound notification and a privacy-preserving UI fixture. Inspect why 19 historical replies could not prove exact origin; do not substitute name-based sending.
3. Resolve group destination/reconciliation holds individually with owner evidence. TPS needs an authorized WhatsApp account/group setup if it is intended to test that channel.
4. Qualify YouTube Shorts and TikTok comments/stories on both accounts, then produce a release-signed build through the secure signing environment and run a modern Android compatibility/soak matrix before internal testers or clients.

Raw evaluation exports were pulled to access-restricted `/tmp/amara-oppo-evaluation-postinstall-20260929.jsonl` and `/tmp/amara-tps-evaluation-20260929-latest.jsonl` on `sanaa-vps`; these may contain sensitive operational details and must not be committed or shared as-is. This report uses aggregate, privacy-safe counts.
