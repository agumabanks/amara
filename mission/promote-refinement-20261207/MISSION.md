# Promote refinement and delivery acceptance

Canonical continuation of the December 7 handoff. Preserve shop/account binding, publication claims, same-content suppression, uncertain outcomes, owner controls and existing local work. No replay to improve a delivery statistic.

## Measured baseline

At session start, both connected phones had installed build 449 with SHA-256 9454f6c0051bda0c2f78bc86140ca40480a53da01da88ceb936e656472ac1480 verified again in this session. OPPO now passes the fresh two-photo path using exactly 01-test.jpg and 02-test.jpg from AAA-Promote-449: selection, design preview, native video playback and Use this video approval reach Start boost. The decoded output measures exactly 5.000 seconds, 720x1280 with audio. The synthetic campaign remains unsubmitted. Evidence is private under /tmp/promote-refine/oppo-fresh-final.log and oppo-synthetic449.mp4. A retained single clip also passed playback/approval at 6.176 seconds. Changing alignment invalidated its approval; Keep editing returned to Review video. The full hardware checklist remains incomplete.

OPPO auto screen off was temporarily adjusted through Settings to stabilize the test, then restored and verified at its original 15 seconds. The five-minute inspection hold was released. Overlay, agent, accessibility and notification services were confirmed running.

Historical OPPO campaigns still contain 2 verified, 1 held, 6 missed and 3 claimed slots: 2/12 verified (16.7%). Claimed slots retain their evidence and must not be replayed. A completed campaign projects claimed slots as uncertain. This is a delivery-slot sample, not reach or conversion.

TPS current campaign has 3 planned destinations and no recorded claims. Snapshot shows persisted battery hold=true at 8% battery; the runtime blocks work at <=15% and resumes at >=16%. Charging alone does not clear it. This establishes a present blocker, not proof of the cause of every historical missed slot. No Promote payload was present in the sampled queue. Historical timing and other runtime blockers remain to be correlated.

## Implemented first increment

- Numbered scenes with accessible earlier/later controls; render and upload receive the resulting order.
- Photo pacing choices 1.5, 2.5, 4 and 6 seconds. Copied recipes retain pacing; old recipes default to 2.5 seconds. Native and backend validate choices. Clip duration/audio remain original and final duration remains bounded at 60 seconds.
- Order or pacing changes clear previews and video approval. The client must review the revised video before starting.
- Preparation indicator and design completion count. This reports design preparation, not fictitious encoding percentages.
- Admission reports a charge-to-16% blocker before starting/resuming a campaign on a held phone. Existing active campaigns and publication records are not modified. A low-battery upload can be saved as a draft without consuming its campaign duration.

## Remaining mission and acceptance

| Increment | Acceptance evidence required | State |
| --- | --- | --- |
| Fresh OPPO full acceptance | Cancel picker, exact named multi-selection, remove/logo/details, 5/10/20 designs, alignments, render failure/retry, Keep editing, edit invalidation, playback/duration, campaign/library/copy/pause/resume/stop on hardware | 450 passes cancellation, remove/re-add, order, pacing, 5/10/20 generation, alignments, playback/Keep editing/approval; remaining cases unverified |
| Visual scene strip | Local bounded photo/video thumbnails; drag ordering plus accessible buttons; no overflow at 320px or large text | Ordering implemented; thumbnails and drag pending |
| Timeline and crop | Per-scene duration, bounded trim and focal point; deterministic rendered order and duration with audio sync | Shared photo pacing implemented; trim/crop pending |
| Canvas overlays | Safe-area title/price/logo positioning and timing; selected view matches final decoded frames | Pending |
| Durable drafts | Process death/relaunch restores scoped recipe and media access; wrong shop cannot read it; edits clear approval; explicit discard and recovery after missing media | Pending; launched-copy recipes already exist |
| Render reliability | Single-photo motion parity, cancellable/retryable work, no stale approval after edits or failed playback, source/output checksum and duration checks | Existing preview checksum/player checks; broader recovery pending |
| Channel output | Explicit treatment for Shorts policy; compare approved creative with each delivered rendition without bypassing policy | Shorts separate card remains; no parity claim |
| Verified distribution | Charged, eligible phone; observe claim-act-verify-finalize for each authorized channel, receipts matching platform evidence; explain misses/holds and preserve ambiguous outcomes | Not accepted; charging hold confirmed |
| Five-second usability | Timed independent client can select media and identify next action in <=5 seconds; task completion/error counts recorded | Unmeasured |

Score delivery only as verified slots/planned slots with the sample and date. Score acceptance as passed/exercised cases, reporting untested cases separately. No subjective CapCut-parity or production-readiness score.

## Validation

Focused Flutter Promote suite: 17 tests passed, including a battery-held draft with visible charging guidance and disabled Start. Backend Promote suite: 6 tests, 61 assertions passed, including decoded duration at custom pacing and rejection of unsupported pacing. Flutter analyze passed. Android focused Promote tests passed 35/35; full release validation is recorded outside Git. The initial validation for 069e2a7 was superseded before completion after review restricted photo pacing to multi-scene movies; still-artwork output does not use this control. The implementation is now installed as build 450 (evidence below); any distributable artifact must use a new versionCode, committed source and exact release-validated bytes.


## Build 450 release and physical evidence

Build source: `d08457e5be2b7cf51deb9bc29658772342b5ee1a`. APK SHA-256: `3943282b6cbb0704d5fc561d5d192b249378fd7bfc079e26a7dfd5a8442ebd59`. The exact validated candidate is installed on OPPO and TPS, with versionCode 450 and installed checksums verified on both. No permanent public APK link was created; the temporary installer link was removed. Documentation recorded after this build does not change its source identity.

Validation evidence is private under `/tmp/amara-validation-d08457e5be2b.reCwRT` and `/tmp/promote-refine`.

- Full Flutter suite: 208 passed; focused Promote suite: 17 passed.
- Full Android first attempts: Release 3,157/3,157; Debug 3,156/3,157. The sole Debug failure was `AgentRuntimeInitTest.awaitReadyReturnsImmediatelyWhenAlreadyReady`, measuring 21 ms against its `<20 ms` wall-clock assertion.
- One bounded rerun of the unchanged nine-test class passed in both variants. Initial full XML and retry XML are retained separately; the final same-source aggregate contains 3,157 passing distinct tests per variant. No test source, threshold or known-failure baseline was modified. `test-attempts.json` records provenance. APK bytes were checked unchanged before and after the retry.
- Backend Promote: 6 tests / 61 assertions. Required boundary, redaction, native and certificate checks completed in a recorded continuation after the explained timing retry. The original failed run remains visible; it is not represented as a clean first attempt.

OPPO build-450 physical checks passed using exactly `01-test.jpg` and `02-test.jpg`: multi-selection; asset-picker cancellation preserving selections; logo-picker cancellation; removal and re-addition without duplicate scenes; moving scene 2 earlier; four-second photo pacing; 20/10/5 design preparation and Center/Right/Left alignments; native playback; Keep editing; final approval; enabled Start boost. The synthetic campaign was not submitted.

The approved MP4 is private at `/tmp/promote-refine/oppo450-approved.mp4`. ffprobe confirms exactly **8.000 seconds, 720x1280**, with an audio stream. Scene labels confirmed photo 02 before photo 01. The first 449 synthetic preview measured 5.000 seconds with default pacing. This is rendering/order/pacing evidence, not an aesthetic or CapCut-parity score.

The tests encountered real operational interruptions: stale Terminal verification was surfaced and recovered by reopening the logged-in Terminal app; long harness scroll gestures missed middle controls and were replaced with short scrolls; the ADB bridge dropped both devices and both were reconnected at their original addresses. Final native approval succeeded after reconnection. These interrupted attempts are retained rather than counted as passes. OPPO auto screen off was restored and verified at 15 seconds, and the inspection hold was released. Normal overlay services were verified running on both installed builds.

## Honest remaining acceptance

The entire OPPO module and paying-client readiness are **not accepted**. Physical logo selection/removal, detail-field variations, deliberate render-failure/retry, full library/copy/quota/lifecycle flows, and real publication/receipt verification still need coverage. The numbered filename rows wrap heavily on the narrow OPPO display; a compact thumbnail scene strip remains necessary. Terminal-session renewal still requires an app switch when verification expires.

TPS reached 19% and was charging in the post-install sample. Its existing campaign still had zero recorded slot receipts out of three planned destinations at 21:42 UTC; all posting windows had passed. The earlier observed low-battery hold establishes a concrete dispatch blocker, but does not prove the cause of every historical missed slot. The final post-expiry snapshot confirmed COMPLETED with all three slots durably MISSED and zero verified deliveries. Charging later did not reopen those slots. No campaign was replayed, and no uncertain OPPO publication was reclassified as verified. Historical OPPO delivery remains 2/12 verified in the sampled campaigns. There is no new reach or conversion measurement.

The first increment is shipped; the remaining mission table above is still open. Prioritize compact visual editing and durable scoped drafts, then trim/crop/overlay tools and measured distribution acceptance. Preserve the existing Shorts treatment until a consistent creative can satisfy its separate publication rules.


## Build 451 follow-up

Professional templates, thumbnail drag ordering, local framing/rotation, clip trim, four independently composed canvases and paired video approvals are now implemented and installed as build 451. Full release and physical evidence, including the unresolved TPS touch-picker gap and unchanged historical delivery counts, is recorded in [the professional refinement mission](../promote-professional-20261208/MISSION.md). The earlier table is the build-450 baseline, not a statement that these newer editor features remain unimplemented. Durable drafts and new verified distribution remain open.
