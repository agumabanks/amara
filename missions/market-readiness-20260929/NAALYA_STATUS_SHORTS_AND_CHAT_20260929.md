# Naalya, Status, Shorts and Sanaa One continuation

Date: 2026-09-29 (Africa/Kampala). Source checkout: `/var/www/cards.sanaa.ug/Sanaa-Agent`.

## Device facts and safe state

- OPPO CPH1933 and TPS450M connected; installed Amara 0.10.84 (97) before this continuation. No new APK from the changes below has been installed.
- Exact `Naalya E-Trade` directory ID `dir-84045e38-05d6-43af-b3d4-9960fd696cb7` on OPPO is an observed WhatsApp group, unique by name, with MONITOR, REPLY, SEND and WRITE allowed. Per-group listening, replies and promotions are enabled. Its interval is **120 minutes** already.
- That group is **paused**, with four historical `UNCERTAIN` group effects, 11 `VERIFIED` effects, two `FAILED` effects, and a last check saying a prior dispatch may have occurred. The recovery path correctly does not replay or create a fresh ad while any uncertain effect remains. Do not manually resume merely because the owner requested the two-hour schedule; reconcile those effects using actual delivery evidence first.
- Group creative preparation uses shop-bound catalogue rotation and cached artwork. The present photo renderer outputs **1080×1920** JPEG posters, a status-like portrait format, not 800×800. It does not prove that Naalya received a new post in this continuation.
- The OPPO YouTube destination is enabled for `@soko24-co`, with interval 60 minutes and cap 11 per day; status said the daily cap was reached. The local Shorts queue snapshot had 168 HELD, 186 PENDING, two UNCERTAIN and 38 VERIFIED. The latest local verified effect was at 2026-09-29 11:46:32 UTC. An earlier upload was externally witnessed raising the channel count from 49 to 50, but today's newest receipt was **not** externally reconciled in this continuation. Never replay either UNCERTAIN upload or bypass the cap for a test.
- OPPO directory has phone-bound `Sanaa One` at `+256780559481` with send/reply permission, and a second name-only `Sanaa One` entry. Name-only outbound targeting is unsafe. An earlier exact-recipient outbound test was delivered. Await a fresh inbound message from the owner/tester to test phone-bound contextual reply; no new chat message was sent in this continuation.

## Changes in source, not deployed

- Added separate WhatsApp Status owner switch (default OFF) and an interval preference (default 120 minutes, bounded 30–10080) to SecureConfig and AmaraSettings. OpenCode `opencode/longcat-2.5-preview-free` added their controls to Flutter Settings; the first broad OpenCode run timed out without edits, and a second bounded one-file run succeeded.
- MorningBroadcastModule now skips its Status leg unless WhatsApp autopilot and the separate Status switch are both enabled. This prevents legacy text-status posting without explicit Status consent.
- **Not yet complete:** the saved interval is not an independent recurring Status scheduler, and the morning Status leg is still text-only. The media Status action exists but lacks a qualified scheduled, shop-bound creative/receipt path. Do not enable the new switch on test or client devices and do not represent Status autopublishing as ready. Meta Accounts Center cross-sharing to Facebook/Instagram is optional, account-dependent and separately owner-controlled; WhatsApp Status alone is not proof of cross-posting.
- Android debug Kotlin compilation passed. Focused MorningBroadcastTruthTest and WhatsAppStatusSettingsTest passed. Flutter analysis had no issues and all 47 Flutter tests passed. The full Android run completed 1288 tests with one failure in the pre-existing `<50ms` Accessibility service-bind performance assertion while the machine was concurrently busy; the isolated AccessibilityAgentServiceStartTest rerun **passed**. This timing-sensitive full-suite run is not represented as green. `git diff --check` passed. No release APK was assembled from this continuation.
- A further bounded OpenCode attempt to prepare the independent Status source timed out during pattern exploration and made no file edits; that scheduler remains deliberately unregistered.

## Next engineering gates

1. Add an independent Status work source and shop-bound media executor that rotates cached verified catalogue ads, honors the owner interval/quiet hours, persists content and idempotency, and holds on uncertain Status effects. Recheck the owner switch immediately before dispatch. Qualify the actual Status media verification surface; a share-sheet tap alone is insufficient.
2. Build and test both Android and Flutter after these edits; inspect/review the source diff. Only then install a signed continuity build on both devices, preserve app data, and run a controlled Status test with owner opt-in.
3. Reconcile each Naalya uncertain group effect read-only with exact target, caption, media and delivery evidence, or obtain explicit owner confirmation for the specific receipts. Do not clear a hold through a generic resume. When safe, run one controlled 120-minute group cycle and capture delivery verification.
4. Verify the newest YouTube Short on the actual signed-in channel with source/caption/account metadata. Keep the existing daily cap and uncertain holds. Continue G3–G7 in `mission/youtube-production-readiness-20260928/MISSION.md`.
5. Test `+256780559481` via a fresh inbound notification/origin-bound chat; measure reply delay and owner-takeover behavior. Never route on the duplicated display name alone.

No group ad, Status post, YouTube upload or Sanaa One message was deliberately dispatched in this continuation. Private device DB snapshots are under `/tmp` on `sanaa-vps`, mode 0600, not committed.
