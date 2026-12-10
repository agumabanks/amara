# YouTube Shorts production-readiness mission

Date: 2026-09-28  
Device: OPPO CPH1933  
Channel: Soko 24 (`@soko24-co`)

## Current evidence

- The original fault was an exact-channel mismatch: Amara expected `@sanaasanaa1774`, while the signed-in YouTube account was `@soko24-co`.
- The destination was corrected and 161 source-bound, pre-dispatch failures with retained verified media were recovered.
- A recovered Short completed every preparation and dispatch gate. Amara recorded `DONE`, its verified count rose from 27 to 28, and the YouTube channel count rose from 49 to 50.
- Build 0.10.83 (96) is installed on the OPPO. Accessibility is enabled and bound, overlay is allowed, notification access and battery exemption are present, and no recent Amara FATAL/ANR was found.
- Automatic channel discovery exists, but build 96 failed its first end-to-end proof because YouTube's launcher resumed a stale editor. Build 97 changes discovery to open YouTube's canonical home URL before selecting the owner-only You tab. It still requires the owner controls and exactly one valid handle before changing settings.

This proves the repaired posting path works. It does not yet certify the module as production-ready.

## Non-negotiable invariants

1. Never replay a `VERIFIED` or `UNCERTAIN` upload automatically.
2. Never upload unless the current signed-in YouTube handle exactly matches the stored destination.
3. Never substitute unrelated gallery media or a silent source render.
4. Preserve source TikTok receipt, shop scope, normalized-media digest, soundtrack clearance, audience, visibility and destination in the upload identity.
5. A tap is not proof. Success requires a fresh, target-bound publication observation.
6. Account, shop, owner-power, media and settings checks must be repeated immediately before dispatch.
7. App update and rollback must preserve receipts, queue states, permissions where Android allows, and duplicate protection.

## Release gates

### G1 — Reproducible integrated source build

- Resolve the unrelated unfinished `avatarads` and `KeystoreVault` compilation failures, or merge the reviewed YouTube patch into a clean release branch containing their completed versions.
- Build from the repository root without copying sources into a temporary snapshot.
- Run formatting, Flutter analysis, focused YouTube tests, the complete Android unit suite, `lintVitalRelease`, and `assembleRelease`.
- Record commit, dirty-tree boundary, tool versions, APK SHA-256, version, ABI and signing certificate.

Pass condition: a reviewer can reproduce the exact APK from the recorded source state.

### G2 — Distribution signing and upgrade/rollback

- Keep device-continuity signing only for the dedicated OPPO test device.
- Produce the distribution artifact with the controlled release/upload key or Play App Signing workflow.
- Prove `adb install -r` upgrade from the current device build retains settings, receipts and queue state.
- Prove rollback behavior for the additive queue changes, without uninstalling or deleting app data.

Pass condition: identity, upgrade and rollback evidence is recorded; no production artifact uses the debug certificate.

### G3 — Automatic channel selection

- Start from a deliberately different valid destination while work is paused.
- Invoke “Use the signed-in YouTube channel”.
- Prove it changes the destination to `@soko24-co` from the owner-only You page.
- Prove a recommendation/video-author handle cannot be selected.
- Prove zero handles and multiple handles leave the prior destination unchanged with an actionable message.
- Prove a stale editor/draft is preserved or explicitly held for owner review.
- Switch YouTube accounts and prove scheduled posting blocks until the newly detected destination is explicitly accepted.

Pass condition: all cases pass on the OPPO's installed YouTube version and in unit fixtures.

### G4 — Dispatch correctness and idempotency

- Cover title, description, channel, audience, visibility, upload-control and publication-verification stages with captured semantic fixtures.
- Test process death/restart before media import, after details, immediately before upload, immediately after upload tap and during verification.
- Test Wi-Fi loss, mobile-data loss, slow upload, YouTube server error and background interruption.
- Prove every possible-dispatch outcome becomes `UNCERTAIN` and cannot auto-retry.
- Prove known pre-dispatch failures can retry only with a new attempt identity and the original source identity.
- Reconcile the existing single uncertain item through read-only channel/history inspection; never re-upload it as a test.

Pass condition: no scenario can produce an automatic duplicate, cross-account upload or false `VERIFIED` result.

### G5 — Queue and media lifecycle

- Classify all held rows by bounded reason code: channel mismatch, source not found, missing retained media, incomplete audio, shop mismatch, editor retained or other.
- Expose counts, oldest age, next eligible item and recovery eligibility without revealing captions or customer data.
- Confirm the 161 recovered rows drain under the one-hour cadence and 11-per-day cap.
- Confirm normalized media stays digest-bound until the upload receipt is terminal, then becomes eligible for bounded cleanup.
- Add capacity alerts before the 500-row queue or media-store limit is reached.

Pass condition: every row has an explainable state and safe lifecycle; backlog cannot silently stall or grow without an alert.

### G6 — Operations and observability

- Show configured channel, currently observed channel, last successful upload, last failure stage/reason, daily-cap usage, next eligible time, queue counts and service readiness in Amara.
- Emit privacy-safe events for channel detection start/success/failure, preparation stage, dispatch acceptance, verification and reconciliation.
- Add a DUMP-protected diagnostic export and a non-destructive device certificate.
- Alert the owner only for actionable states: account mismatch, permission loss, uncertain upload, repeated selector drift, queue capacity or soundtrack clearance loss.

Pass condition: an operator can distinguish waiting, held, dispatched, uncertain and verified without opening private app storage.

### G7 — Live OPPO soak and rollout

- Run at least 24 hours continuously and seven calendar days of bounded observation.
- During the soak, exercise device restart, app update, screen lock/unlock, Wi-Fi/mobile handoff and one deliberate YouTube account mismatch.
- Reconcile Amara verified receipts against the channel's new-video count and newest-video metadata daily.
- Require zero duplicates, wrong-account uploads, wrong-shop uploads, silent-media uploads, crashes or unresolved permission loss.
- Confirm cadence and daily cap in `Africa/Kampala` across midnight.
- Document rollback and pause controls, then stage rollout before broader production use.

Pass condition: the observation report meets every criterion and has no unexplained count difference.

## Completion artifacts

- Reviewed source diff/commit and reproducible build log.
- Unit, integration, Flutter analysis and lint results.
- APK/AAB identity and signing evidence.
- Upgrade, rollback and OPPO device certificates.
- Scenario matrix for account, network, restart and dispatch boundaries.
- Queue classification and uncertain-item reconciliation report.
- Before/after channel evidence and 24-hour/seven-day observation summaries.
- Operator runbook containing pause, recovery, account-change and rollback steps.

The mission is complete only when G1–G7 pass. A working upload or a green unit suite alone is insufficient.
