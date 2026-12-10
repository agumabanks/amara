# Offline sync and Android compatibility continuation

Date: 2026-09-29. Source remains the dirty `/var/www/cards.sanaa.ug/Sanaa-Agent` checkout on `sanaa-vps`; do not reset or attribute unrelated changes to this continuation. No backend migration, release APK, customer message or publication was deployed.

## Changes in this continuation

- The continuously running `AgentService` now declares Android's `specialUse` foreground service type with a concrete business-assistant explanation in the manifest. The service uses that type on API 34+; older Android uses the legacy two-argument foreground call. This removes the Android 15 daily `dataSync` runtime-budget mismatch. Play Console acceptance and real modern-device behavior remain separate release gates. The short TikTok test service remains `dataSync` and stops on its own schedule.
- `HealthSnapshotOutbox` keeps bounded, private, timestamped device-health samples on the phone. `BackendSync` queues before network I/O, sends samples only after the server advertises `heartbeat_history_version=1`, and removes a sample only when the server echoes its stable ID. With an older server, current heartbeat reporting continues and historical samples stay local. Disabling operational reporting clears unsent samples. The allowlist excludes chat content and raw logs.
- The staging `AgentController` now advertises capability after its schema migration, accepts an optional sample ID and original observation time, stores retries idempotently under a unique device/sample key, and echoes the ID. Its latest-status query orders by observed time so delayed uploads do not masquerade as current device state. Migration `2026_09_29_000001_add_heartbeat_sample_identity.php` adds the key.
- `AgentEventOutbox` now stores privacy-filtered work/effect events before Cards has confirmed a shop binding. It retains the signed shop scope privately, promotes only matching-shop rows after binding, and confines unknown-binding retries to the original shop. The event payload never exports the raw scope, target, caption or customer text.
- WhatsApp manager consultation requires a valid manager destination and a durably saved report before the customer receives a handoff acknowledgment. If that cannot be established, the customer reply is held. After a verified customer reply, a failed manager handoff is reported explicitly rather than being marked complete.
- The ARM64-only ABI filter was replaced with a three-ABI allowlist (`armeabi-v7a`, `arm64-v8a`, `x86_64`). An unrestricted test package included `x86` native code without a Flutter engine, so it was not a usable x86 package. The final APK contains both `libflutter.so` and `libsanaa_agent.so` for each of the three supported ABIs, with no `x86` entry. Package contents alone do not establish arbitrary-device compatibility.

## Verification

- Full Android debug unit suite passed after the event-outbox change (`:app:testDebugUnitTest`, 3m 11s). Prior focused Android data-egress, health-outbox and service-type tests plus release lint passed (`:app:lintVitalRelease`, 2m 58s). `git diff --check` and PHP lint passed.
- The standalone in-memory SQLite/Laravel model test passed retry identity, two-device isolation, capture-time ordering, unique constraint and migration rollback. It did not touch the production database.
- After the final source changes, `git diff --check`, `:app:testDebugUnitTest`, `:app:compileReleaseKotlin`, and `:app:assembleDebug` passed together (3m 57s). After the ABI filter change, `git diff --check` and `:app:assembleDebug` passed again (52s). The debug APK is `app/build/outputs/apk/debug/app-debug.apk`, version 0.10.84/code 97, SHA-256 `f4db0d0ab5e59271a0ff2ffad246e4a987004160774bd53ec948d0ebb939c94b`. This is a debug package, not a signed release.

## Still required for the owner's launch promise

OPPO has Accessibility enabled but crashed/unbound. Await confirmation that it is available before changing its phone-control state or installing a continuity build; TPS is not currently connected. Qualify YouTube, TikTok and permitted WhatsApp groups on installed, signed builds with account/shop/target/media checks, uncertain-effect reconciliation, process restart and network tests. Run a modern Android service/device matrix and the 24-hour/seven-day observation. Complete the $20/month entitlement and support gates, as well as live manager-handoff tests. `specialUse` requires a Play Console declaration and review per Android's official foreground-service type guidance.

OpenCode LongCat 2.5 Preview successfully implemented the two `GrowthStore` query methods in the prior continuation. A later read-only lifecycle review stalled and timed out without findings or edits. The primary agent integrated and tested the changes above.
