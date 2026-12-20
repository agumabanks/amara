# Amara reliability work · 20 December 2026

This is the first engineering pass through the [mission](README.md). [Tickets](tickets.csv) preserve the operational proof needed for each open issue. No commercial acceptance is implied.

See the [TikTok follow-up](TIKTOK-2026-12-20.md) for the next field sample, Story and comment findings, and [canonical source changes](source/README.md).

## Starting point and evidence

Both registered phones matched build 544, canonical revision `5633292a00a0`. Both ran the same regular WhatsApp version, 2.26.49.97. Neither was showing WhatsApp during the passive follow-up. Both had gallery read permission. The OPPO login state remains unconfirmed. Keep customer replies paused. Owner account verification, Android consent and approval of any changes to destinations remain separate.

The [ledger review](LEDGER-REVIEW-2026-12-20.md) reconciles all 219 references. The 12:59 TPS pending record now reads uncertain. All 86 unresolved records remain out of automatic replay. There is no new delivery credit. The [comparison file](ledger-review-2026-12-20.csv) is for inspection only.

## Changes and remaining limits

| Ticket | Implemented and tested offline | What still needs proof |
| --- | --- | --- |
| A1 | Detect matching regular WhatsApp logout or registration windows. Keep local holds across restart. Exclude WhatsApp discovery, prioritization and cached routes. Require recent Chats evidence, fresh shop and owner screen-lock confirmation. Block older or undated notifications after review. | Android must actually expose a recognized screen. An account lost before installation may have no new event. The owner checks the intended number and groups. No automatic account-number matching. After review, an inbound screen scan without a dated message cannot authorize a reply. |
| A3 | Recognize the alternate Terminal login screen. Stop recovery and respect cancellation during provider reads. The two new failing cases passed in a 23-test standalone run. | Same-shop recovery, quota isolation and signed access versus network-only availability in the field. |
| B1 | Require acknowledged durable state and matching receipt identity before delivery projection. Reject a competing insert, a lost write or an orphan overwrite. | Independent evidence of what was actually delivered. Retain the original unresolved records even if a later marker appears. |
| B2 | Differentiate video permission and missing or unusable controls. Check the original and preparation chain before staging, including gaps and collisions. Check again before dispatch. The standalone set passed 24 cases. | Actual subgroup permissions and delayed controls on both layouts. The known permission on both devices does not rule out media or screen failures. |
| B3 | Recheck the exact chat pane, phone Updates tab, ownership, video player and scene around recognition. Preserve the existing deadline, scan limit, caption and artwork requirements. Standalone navigation and proof checks passed 39 cases. | Repeat observation on both layouts during existing permitted work. Establish which historical editor and viewer delays recur. |
| C1–C2 | Align exact ordered gallery slots and selected layouts, probe before binding and trace HTTP status, slot and asset fingerprint. Keep layout rejection local. Defer a missed unbound group period to the next normal interval without creating a receipt. | The original URLs for the 50 preparation failures were unavailable. Recheck mutable content, aggregate gallery limits and cache reuse across renderer variants. No claim that every 404 is eliminated. |
| C3 | Refuse conflicting hint and draft text, changed or overlapping editors and unproven legacy photo exits. Three regressions reproduced before the fix. All 33 standalone tests passed afterward. | Unfocused hints alone cannot explain or clear 727 historical holds. Confirm the intended public profile, owner control and draft safety in actual use. |
| L2 | Record opaque publication references, selected pre-queue holds and work-to-transaction links. [Offline reconciliation](reconciliation/README.md) has 14 synthetic tests. | A missing proposal can mean downtime or lost observation. Frozen schedules, verified evidence and complete per-phone eligibility remain necessary. No rates from partial data. |

Standalone tests overlap with Android suites. Counts are not additive. No automatic historical backfill, credential change, audience change or synthetic dispatch is part of this work.

## L1 · Canonical integration

The integration branch is `codex/amara-360-1219-lead` in the canonical repository. Its separate checkout is `/var/www/cards.sanaa.ug/amara-360-1219-lead`. The app in Sanaa-Agent was left alone. Source commits include `68e5f84` for observations, `e63e260`, `b6e6b94` and `68c899b` for receipts, `e4424eb`, `66062a9` and `417e6f4` for media, `e2c9db8`, `a9d707f`, `336a999` and `8a696c1` for access, `0b93618` for missed group periods, `662b471` for viewer recovery, `9c3bc2f` for Terminal, `04727d0` for gallery eligibility and `21e04f9` for TikTok. Shared integration is recorded in Git.

The six later commits on `codex/amara-outreach-545` still declare 544. They were reviewed separately. They do not establish an installed baseline. A complete comparison of unrelated Studio changes remains open.

| Revision | Decision |
| --- | --- |
| f39bac9 | Revise the split-pane and bounded viewer ideas against 544. Defer rotation and broader community changes. |
| 8e41618 | Defer service-copy and rotation changes outside this reliability pass. |
| b5177d7 | Defer the expanded comment workflow. Preserve stricter draft checks in the existing navigation path. |
| 55a1c1d | Defer the coupled history and Studio rotation changes pending their own eviction and cadence review. |
| 8955726 | Adapt viewer bounds. Retain 544 price and title proof because the alternative depends on a different renderer. |
| df49326 | Defer the portrait redesign and headline sizing. No template or font changes are included. |

## Independent review and disposition

The initial combined Android suite passed 154 cases on revision `6a2008e`. Later integration added the Terminal, gallery and TikTok changes. Build 546 was withdrawn before installation when the reviewers identified additional risks. No 546 APK is approved for deployment.

- A stale group tap could lend credibility to a personal slide. A disabled upload warning or an unusable audience label could also be missed. The legacy TikTok photo reader could back out under an overlay. Four synthetic regressions reproduced these paths. Revision `d205744` passed 46 focused viewer and navigation tests, preserving the original positive cases.
- A losing preflight could write a cancellation observation over the winning worker’s verified state or mark an ongoing dispatch uncertain. Two additional tests failed on the candidate and passed after revision `5597272`. The resulting transaction suite passed all 44 tests.
- A re-created WhatsApp follow-up or meeting reminder could carry a new queue timestamp despite having an older origin. The review requires checking the original incoming message and commitment creation times. Replies and follow-ups must retain their existing owner controls.

Run `python3 -B check_integration.py` from the mission directory to compare the original and updated records and run the offline reconciliation tests. These checks do not authorize any phone action.

## Next review

Open work includes power and pause attribution, notification intake quality, runtime health, group chat and My Status, customer reply controls, approval holds, TikTok Stories and comments, Instagram and restricted Shorts. Review screen changes and permissions separately on each device. The [field review](FIELD-REVIEW.md) requires natural observation at two, 24 and 48 hours and seven supervised days. Keep insufficient samples visible.

## Candidate validation

Build 547, version 0.10.526, commit b7b17330ad8b5555a68759317243d5f552b95734, passed the clean validator from the committed canonical checkout. Debug and Release each passed 3,575 tests with 0 failures, 0 errors and 0 skipped. The 3,524-test build-544 identity set is retained and 51 new test identities are present. The APK SHA-256 is 544ad5d0c7388e130c5cc7e919b8d4d8c5d9403c06fa100ed6dbfe6d6174706b. The signer SHA-256 is 83a1760330649b8de634583dde0a3ec853751fcdddea41fbf2cf026315960729. Native sanitizer tests, backend suites, Flutter tests, side-effect boundary and evidence redaction checks passed. The exact artifact is archived at /root/amara-validated/547-b7b17330ad8b.

This validates the artifact and source. It does not establish phone health or commercial readiness. Installation remains staged one phone at a time with retained-settings and service checks.

## Two-phone release installation

On 2026-12-20 the exact archived Build 547 APK was staged and installed in the required order, TPS450M first and OPPO CPH1933 second. The staged and installed APK SHA-256 was `544ad5d0c7388e130c5cc7e919b8d4d8c5d9403c06fa100ed6dbfe6d6174706b` on both phones. The signer SHA-256 remained `83a1760330649b8de634583dde0a3ec853751fcdddea41fbf2cf026315960729`.

- **TPS450M** reached version 547, retained all 56 checked settings, kept the Studio configuration and persisted control, shop, schedule, quota, slot and dispatch records, and passed the service, accessibility, notification, signed-selection and owner/battery checks. The loop is running in `WAITING` with governor `NORMAL` and owner active. Kinetic headline review passed on all four surfaces with at most two lines and weight 900. The observation health snapshot still reports `healthy: false` with 153 existing blockers. No publication or replay was attempted.
- **OPPO CPH1933** reached version 547, retained all 56 checked settings, kept its Studio configuration and persisted control, shop, schedule, quota, slot and dispatch records, and passed the retried service, accessibility, notification, signed-selection and owner/battery checks. The loop is running in `WAITING` with governor `NORMAL` and owner active. Kinetic headline review passed on all four surfaces with at most two lines and weight 900. The first post-install probe observed a short service-startup gap and was retried after the inspection hold was released. The successful retry reports `healthy: false` with 378 existing blockers. No publication or replay was attempted.

These installs verify the release handoff and retained state. They do not clear historical work holds or establish commercial readiness. The field review at two, 24 and 48 hours and seven supervised days remains open. The remaining unresolved history and any WhatsApp relink or owner verification hold must be cleared through the existing guarded workflow.
