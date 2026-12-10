# TPS TikTok posting gap — 28 September 2026

The owner's report is supported by the retained receipts: the latest verified TPS feed publication in the inspected logs is **27 September 2026 at 10:59:51 UTC / 13:59:51 Kampala time**. Fresh exports through 28 September 13:15 UTC show no later verified TikTok feed publication. See EVIDENCE.json for coverage and hashes. OPPO was not connected during this follow-on inspection; its continued posting is the owner's report, not a fresh comparison measured here.

## Confirmed blockers

1. Across the fresh retained window, 66 TIKTOK_POST_PUBLISH outcomes escalated with `TikTok media evidence store full; review retained publications`. The latest capacity event at 12:52:49 UTC stopped after `render_started`, before `render_ready` or external dispatch. There were no `tiktok_media_auto_reclaim` events in the window. These are work outcomes, not 66 failed uploads or unique videos.
2. The 13:09:51 UTC attempt could not reopen Soko Terminal. Terminal was installed, enabled and not suspended, but an initial launcher intent failed to resolve. A direct launch of its declared MainActivity succeeded; read-only UI inspection showed Point of Sale. A later launcher resolution succeeded. No login, shop change or transaction was performed. The precise cause of the temporary launcher failure is not established.
3. Twenty-seven outcomes in the same window escalated for unavailable acceptable headlines; four failed Terminal reopening and one recorded DNS resolution failure. These are additional causes, not all one cache problem.

Amara was still on 0.10.77 / 90. Its loop was running, network online, normal thermal state, approximately 24–25% battery, and substantial posting-time budget remained. Fresh Accessibility was enabled/bound/not crashed; this supersedes the earlier WhatsApp review's disabled observation. The earlier disabled state should not be presented as the sole current cause. WhatsApp Autopilot remains off in the latest exported blocker history; it was not toggled.

## Code finding and repair

`AmaraCreativeLibrary` stored reusable render outputs using `BoundTikTokMedia.prepare`, including its 512 MiB cap and publication-evidence error wording, but supplied **no reclaim callback**. Unlike publication evidence, this artwork is regenerable: `prepareBoundTikTokAd` copies its bytes into the separate immutable publication store before dispatch. Filling the reusable library can therefore stop rendering forever even though publication-store reclaim code exists. The absence of reclaim events and the rendering-stage failure are consistent with this cause, but the generic installed-build error does not prove which directory is full; exact on-device directory sizes were not accessible from the release package.

Changes:

- Added `ReusableCreativeCache.kt`, restricted to `amara-creative-library`. It evicts oldest recognized reusable artwork and its lookup bindings only when capacity requires it.
- Publication stores, original receipts, uncertain effects and their permanent no-replay markers remain untouched. The new cleanup rejects publication-store paths.
- Cache hits refresh recency. Evicted artwork can be rendered again; cache eviction does not create publication tombstones.
- Reusable-cache capacity errors identify that cache rather than claiming publication evidence is full.
- Added regressions for capacity cycling, regeneration, preservation of a separate possible-publication file, and refusal to clean publication directories. Existing bound-media cleanup/immutability tests are included in validation.

This is source repair, **not a deployed fix or proof posting resumed**. Do not clear all media, change the receipt retention policy, retry uncertain posts, or increase the cap as a substitute for lifecycle management.

## Deployment and next evidence

Keep Avatar Ads files untouched. The full shared app compilation failed in unfinished KeystoreVault; WhatsApp's isolated native suite passed 243 tests, while lint failed across the project. See `mission/whatsapp-group-reliability-20260928/review/VALIDATION.md`. The isolated test harness is not a deployable application.

After an integrated candidate is buildable, include this cache repair, produce version/APK/signing evidence, and deploy through the device-recovery procedure with the authorized scope. Verify actual per-store usage/reclaim counts and the next naturally eligible scheduled publication's VERIFIED effect. If the protected publication store is genuinely full and no safe candidates exist, retain that hold and investigate exact receipt/queue references; do not delete uncertain evidence.

A bounded inspection pause was used while opening Terminal. It expires automatically after three minutes; no permanent owner setting or posting schedule was changed. No synthetic post was sent.

## Terminal follow-up

The post-launch export through 13:23:42 UTC records renewed signed Terminal identity observations and no remaining `device:terminal_shop` blocker. The loop was running/WAITING with owner power on. It contains no new external effect after the recovery, so posting resumption is not claimed.

## Cache regression result

The isolated native compilation and 37 focused tests across 4 suites passed, with zero failures/errors/skips. This covers reusable cache eviction/regeneration, immutable bound media, protected uncertain receipts and bounded Terminal recovery. See test-results.json and validation.log. This candidate is not installed.
