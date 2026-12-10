# Oppo unattended audit — 8 October 2026

Amara is operating and delivering useful work, but is **not market-ready**. The most serious findings are a two-day observability gap, unreliable unattended TikTok identity/navigation, uncertain media deliveries, and incorrect customer-facing replies. A successful send is not proof of a useful or accurate answer.

All dates below use Africa/Kampala. Evidence is in [evidence.json](evidence.json); [audit.py](audit.py) reproduces the aggregates from the private local snapshot at `/tmp/amara-audit-20261008`. Customer names, message bodies, credentials, and original databases are not included in this report.

## Evidence and limits

- Target: Oppo CPH1933, ADB `192.168.1.65:40907`; initial installed build 187 / 0.10.174. Its installed APK SHA-256 matches frozen 187: `ecdb7b028d54bb346f32c25668d51e546d6cbdd1a684ca883d650334f6c20949`.
- Eleven exported journal segments retrieved, approximately 204 MB with the fresh active copy substituted. All parse without malformed lines. One older segment records a capacity limit.
- Six private databases copied: canonical memory/side effects, work queue/plans, module receipts/activity, TikTok observations, Shorts queue, and chat events. Each returns `ok` from SQLite `integrity_check`.
- These are live, sequential copies, not an atomic device image. Exact counts have a capture cutoff and may advance as normal work continues. No claim of a complete 48-hour execution trace is justified.
- Counts below concern records created from **6 October 00:21** to the snapshot early **8 October**, with their state at capture. They are neither unique customer counts nor production reliability SLAs.

## What actually worked

| Kampala day | Verified group ads | Verified TikTok feed posts | Verified WhatsApp replies |
|---|---:|---:|---:|
| 6 October, from 00:21 | 22 | 7 | 17 |
| 7 October | 25 | 5 | 9 |
| 8 October, before capture | 2 | 3 | 0 |
| Total | **49** | **15** | **26** |

These are canonical `VERIFIED` transactions, corroborated by module receipts; the 26 replies also appear as verified sent chat events. They exclude queue completion, skipped tasks, and attempts that may have sent without proof. The 49 group successes coexist with 11 new uncertain group transactions and one failed group transaction. Fifteen verified TikTok transactions coexist with one failed canonical transaction and many earlier holds that never reached a publication transaction.

Nightly maintenance preferences show a normal run on 7 October. A fresh read-only export shows online connectivity, battery 100%, bound Accessibility, a running service, and an active loop. A bounded live TikTok probe reads the own profile, Home, and a post. It sends no comment or publication. These are current observations, not proof of continuous health or a repaired overnight navigation path.

No verified sales are recorded in the audited revenue ledger. Publication volume must not be presented as sales, conversions, or return on investment.

## Findings and remedies

### 1. Operational logging silently expired — high priority

The active journal ends at **6 October 00:21:02**, immediately before its configured deadline at 00:21:21. The fresh export on 8 October simply copies that stale file. Private preferences confirm `rolling_release=false`; `release_install` refers to an older installation. Build 187 is debuggable and `AgentRuntime` initializes rolling observation only when `BuildConfig.DEBUG` is false. A manual evaluation start also sets rolling observation to false. The agent continued working while the journal recorded nothing.

Fix: initialize continuous diagnostics for device-continuity builds too; persist continuous observation independently of the current bounded manual file. When a manual file expires, leave its bytes/deadline intact and start a separate continuous segment. Ensure file names do not collide when starts occur in the same millisecond. Preserve the installed capacity rotation rather than suppressing activity at the segment limit. Export a sidecar distinguishing export time, last event time, window deadline, and observation mode, and preserve event-file timestamps. Skip copying unchanged retained segments.

Acceptance: restart the same installed build with legacy expired manual preferences, then prove a new event is recorded without changing the expired file. Also prove a standalone manual-only window remains bounded and a stale export honestly reports its last event time.

### 2. YouTube repeatedly chooses retired artwork ahead of eligible sources — high priority

The Shorts queue contains **187 pending v7**, **one pending v8**, and **51 pending current v9** exports. Its oldest pending source is v7. `ShortsWorkSource` selects that source before claiming a slot, then `CreativeRevision` rejects the immutable old ad. The source remains pending because the publisher is never entered. This repeats and prevents the eligible v9 sources behind it from being selected. YouTube has five failed retired-artwork slots across 6–7 October, additional backoffs, and no new verified upload in the audited interval.

Fix: select the oldest pending export in the exact shop that uses the current reviewed ad version, before claiming a posting slot. Keep old payloads and receipt holds unchanged. The existing source-publication, prior-dispatch, soundtrack, channel, shop, and upload-verification checks remain required.

Acceptance: an old source and a missing-version source ahead of current sources must not starve them. Other shops, catalogue variants, held sources, uncertain uploads, and already verified uploads remain ineligible. A successful future native YouTube export/upload still needs observation; queue selection alone does not prove it. The captured Shorts store is already 461 of its 500 retained-row limit; long-run capacity and retention remain a launch gate, because `offer` stops accepting new sources at that limit.

### 3. TikTok unattended identity/navigation remains unreliable — high priority

Module receipts contain **56 held feed attempts** for an unreadable own profile. Community work has **73 unique failed-before-dispatch receipts**: 57 unreadable profile, 15 unreadable search/post navigation, and one profile timeout. There is no new verified community comment. The activity table includes repeated attempts, so it must not be used as a unique-publication denominator.

The fresh probe succeeds at profile/Home/post reading. This demonstrates that the failure is intermittent or depends on the starting surface; it does not establish a root cause for all recorded failures. No account identity guard was weakened. Remaining acceptance must capture the exact surface on a natural failing attempt and prove recovery from Search, comments, share sheets, and unreadable feed items across normal scheduled runs.

### 4. WhatsApp incoming-thread verification fails and customer work is held — high priority

There are 14 unique route/header/message verification failures and one expired-route failure in module receipts. The activity log records **43 repeated failures** of the combined conversation/message proof. Eleven inbound items need review. Four replies were held because the thread changed during preparation, and another was held before dispatch: these protections are necessary. At least 15 completed replies were duplicate suppression, not new sends.

Fix: add bounded failure diagnostics recording the observed package, exact-header match, visible-message count, full-match count, collapsed-prefix count, and route-open status. No customer text or names are recorded in this new event. This separates previously indistinguishable causes without guessing a destination or relaxing the send proof.

The update also retains the previously staged hidden-subtitle group-header locator and its five regression tests. It requires the full Group Info identity proof; it does not treat an empty subtitle as identity or reconcile a receipt.

Still required: native fixtures/evidence from the actual failing thread. Do not automatically reopen owner-closed work or replay uncertain replies to increase completion numbers.

### 5. Delivered replies contain identity and commercial-context errors — high priority

An anonymized review of the latest four answered threads found:

- A familiar identity check received a response claiming it was the person the sender expected, instead of identifying Amara.
- A supplier's multi-package cake price list triggered a request for a delivery pin, incorrectly treating a supplier offer as this shop's customer order.
- A digital marketing service discussion received a physical delivery/pickup question and a promise to prepare a quote without evidence of a quote artifact.
- A short acknowledgment received another low-information acknowledgment. This is lower priority than the identity and transaction-context errors.

Fix: give short, explicit identity checks a grounded Amara/AI identity response before model generation; keep compound product questions in the contextual path. Exclude unsolicited multi-package price lists from the automatic delivery/payment shortcut while retaining explicit customer delivery/purchase requests. Strengthen the persona to distinguish suppliers from customers and digital-service briefs from physical delivery details. Hold generated promises to prepare/send a quote or invoice unless a saved business artifact exists. These changes apply to newly generated replies; already sent history is not rewritten or resent.

Limits: supplier and digital-service prompt changes still require natural reply-quality observation. They do not prove broader catalogue grounding or completed quote generation. Missing knowledge and commitments still need the existing verified business workflow or owner review.

### 6. Uncertain delivery and false recovery cues obscure readiness — high priority

The period adds **11 uncertain group deliveries**, **two uncertain Stories**, and **two uncertain Status publications**. Neither Story nor Status has a verified publication in this period. Historical uncertainty totals are larger and include retained/archived rows; those totals must not be mistaken for currently active retries.

Several active health-history rows have `resolvedAt=0` but still carry evidence saying a later health check no longer observed the condition. That evidence belongs to an earlier episode and incorrectly suggests the recurring issue recovered.

Fix: remove obsolete resolution evidence whenever an issue is observed again. Keep recurrence counts and require a later observation before marking the issue resolved. Do not clear publication uncertainty or resend content merely because a work item was archived.

## Remaining launch gates

| Gate | Status and evidence required |
|---|---|
| Unattended diagnostics | Repair implemented; needs installed-build rollover/restart and continuous soak evidence |
| TikTok feed/community | Feed deliveries exist; intermittent profile/search recovery and relevant community responses remain open |
| WhatsApp group media | Deliveries exist; 11 new unknown outcomes require exact-row reconciliation, not replay |
| Customer replies | Verified sends exist; remaining routing failures and reviewed reply quality remain open |
| Digital services and supplier orientation | Regression fixes added; native customer-quality acceptance remains open |
| Status and Stories | No verified native publication in audited period; matching artwork/caption/account proof required |
| YouTube | Queue starvation fix added; successful current-artwork native export/details/upload proof required |
| Follow-ups | Existing owner-closed items are not successful follow-ups; no new due follow-up acceptance in this evidence |
| Catalogue/Terminal background access | Intermittent fresh signed-shop failures remain; never reuse an expired lease or bypass login |
| Commercial value | No audited verified sales; customer qualification and attributable sales evidence required |
| Long-run bounded storage | Shorts retained-row capacity is nearly full; admission/retention behavior and multi-day growth need acceptance |
| Distribution | Device APK uses the existing debug certificate; production signing, distribution, and OEM/background acceptance remain open |
| Manager configuration | Missing manager destination remains visible; never infer a number or send an unauthorized update |

## Validation and deployment

Installed **189 / 0.10.176** by replacement on the same Oppo, preserving application data. Installed APK SHA-256 matches the frozen certified artifact: `6e97ffc586fe6925cde5335abf97672b51ff6be8cc8670e5411186475bd0451c`. The existing signing certificate is unchanged. Provenance and checks are in [validation189.json](validation189.json).

Validation: **1,790 Android tests passed**, with zero failures/errors/skips; **59 Flutter tests passed**. Debug ARM64 assembly and release Kotlin compilation passed. Existing build warnings remain. Device certification found accessibility enabled and bound, overlay/notification access and battery exemption present, AgentService running in the foreground, and no recent fatal crash or ANR.

[Preservation evidence](preservation189.json) confirms all 342 captured uncertain receipt rows, 427 contact permissions, 47 group grants, 38 owner group configurations, 275 saved posting slots, posting configurations, owner power, creative hold, and posting schedule were preserved. No uncertain receipt was cleared or replayed.

Fresh installed-build observation reports `continuous_observation=true`, `rolling_release=true`, and newly recorded events. This proves logging restarted; future rollover/restart and multi-day soak acceptance are still required.

A natural community attempt after installation read the own profile successfully but stalled during search discovery before dispatch. A subsequent read-only search probe requested a multiword query; the native Search landing frame showed only its first word in the editable field and suggestion rows. The generic setter passes the complete string to Android and checks exact equality. The captured frame does not establish whether TikTok changed the value, input failed, or the frame retained earlier state. Do not infer a root cause or weaken exact-query proof from this evidence. No test comment, message, or publication was dispatched. Search entry/transition remains an explicit launch blocker.

The certified source and APK are frozen at `/root/amara-internal-builds/20261008-189-audit-6e97ffc5`. Raw evidence remains private at `/tmp/amara-audit-20261008`; the reproducible report contains anonymized aggregates only.
