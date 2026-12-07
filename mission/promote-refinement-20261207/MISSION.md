# Promote refinement and delivery acceptance

Canonical continuation of the December 7 handoff. Preserve shop/account binding, publication claims, same-content suppression, uncertain outcomes, owner controls and existing local work. No replay to improve a delivery statistic.

## Measured baseline

Both connected phones have installed build 449 with SHA-256 9454f6c0051bda0c2f78bc86140ca40480a53da01da88ceb936e656472ac1480 verified again in this session. OPPO now passes the fresh two-photo path using exactly 01-test.jpg and 02-test.jpg from AAA-Promote-449: selection, design preview, native video playback and Use this video approval reach Start boost. The decoded output measures exactly 5.000 seconds, 720x1280 with audio. The synthetic campaign remains unsubmitted. Evidence is private under /tmp/promote-refine/oppo-fresh-final.log and oppo-synthetic449.mp4. A retained single clip also passed playback/approval at 6.176 seconds. Changing alignment invalidated its approval; Keep editing returned to Review video. The full hardware checklist remains incomplete.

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
| Fresh OPPO full acceptance | Cancel picker, exact named multi-selection, remove/logo/details, 5/10/20 designs, alignments, render failure/retry, Keep editing, edit invalidation, playback/duration, campaign/library/copy/pause/resume/stop on hardware | Fresh two-photo playback/approval passed on 449; remaining cases unverified |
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

Focused Flutter Promote suite: 17 tests passed, including a battery-held draft with visible charging guidance and disabled Start. Backend Promote suite: 6 tests, 61 assertions passed, including decoded duration at custom pacing and rejection of unsupported pacing. Flutter analyze passed. Android focused Promote tests passed 35/35; full release validation is recorded outside Git. The initial validation for 069e2a7 was superseded before completion after review restricted photo pacing to multi-scene movies; still-artwork output does not use this control. New source is not installed build 449; any distributable artifact must use a new versionCode, committed source and exact release-validated bytes.
