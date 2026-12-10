# WhatsApp repair and acceptance plan

Date:29 October2026, Africa/Kampala. Baseline: OPPO CPH1933, Amara324/0.10.306, canonical source91f1845c5ab50dcf5489e878fae3b6e159459ad0. Audit has35 features, all below9/10 or NT. This plan changes no ratings, enables no queued customer work and certifies no lane. Source324 has2753 passing Android tests per variant but no ordinary-customer end-to-end acceptance. User has standing approval for validated installations; no repeated install-permission requests. Preserve exact artifact verification and disclose reporting backfill.

## Priority and sequence

1. Establish independent event accounting, fix intake and complete useful correct-thread replies.
2. Prove owner/permission/duplicate safeguards and device recovery; these are dependencies for every outbound lane.
3. Prioritize controlled groups and text/image/video Status once their dependencies pass. Develop narrow slices independently where safe; no concurrent device control.
4. Complete follow-ups, human handoff, reporting and the quote/booking/reminder/aftercare lifecycles.
5. Rerun all35 features, then scoped soak and independent review. Do not infer24/7 readiness from a short supervised test.

## What earns9/10

The owner's current minimum is **8/10 for every one of the35 features**. The existing functional, safety and device acceptance scenarios below remain required. An8/10 claim needs the complete scoped feature to work on OPPO, exact account/recipient/content/result evidence, passed safety cases, and at least one meaningful interruption/recovery case. Source tests, enabled settings, one successful diagnostic, uncorrelated local receipts and NT rows cannot satisfy that minimum. Preserve the prior9/10 goal as the stronger operational target. Meeting the minimum alone does not close the mission's7-/30-day or production gates.

The target is evidence-backed readiness, not90% successful messaging. Use a five-part rubric per feature: function0–3; identity/permission/duplicate safety0–2; interruptions/recovery0–2; usability0–1; independently reproduced real-device/pilot evidence0–2. Award9 only with function3, safety2, recovery2, independent evidence2 and no material usability blocker. A setting/menu alone cannot meet function3; automated tests alone cannot meet independent evidence2. Any unresolved wrong-recipient/account, unapproved send, duplicate dispatch, replay of uncertainty, data leak or false-completion issue blocks9 regardless of total. Supported formats and account types must be explicit; unsupported requests get honest handling and are not silently certified. NT stays NT until the required scenario is exercised.

## Incoming and reply acceptance targets

These are proposed acceptance targets, not achieved results or statistical claims:

- Build a real scenario matrix of at least100 distinct controlled inbound events across multiple conversations, days and lifecycle conditions; spread tests over time and use actual controlled senders. Cover greeting, inquiry, correction, burst, repeated identical text, incoming while another task runs, muted/no notification, cold process, listener/accessibility loss, screen-off, offline/reconnect, account switch, opt-out and owner response. Include groups separately.
- Reconcile100% of controlled source-device messages with a single accountable event or explicit failure/hold; zero silent loss. Capture missed opportunities from source-device records, not only Amara's successes. Preserve original event time and both first/late outcome evidence.
- Healthy supported conditions: target at least99% detection within60 seconds, at least99% missed-event discovery within2 minutes of the phone becoming available, and at least98% of eligible automatic replies verified within2 minutes of the configured grace ending. Measure contention and outage time separately and report total wall time too; do not improve results by hiding busy or disconnected periods.
- Answer quality: at least95% independently judged useful, factual and appropriate across the reviewed cohort;100% of critical commitments grounded. Ambiguous/owner-held requests are tracked separately with a useful handoff/blocker; a held message is not a sent reply. No automatic response is required for every possible incoming: owner takeover, opt-out, unsupported content and missing group permission must be respected.
- Pilot: collect at least200 eligible natural incoming opportunities across at least7 days for preliminary per-lane results, with raw counts, uncertainty intervals, missing coverage and exclusions reported. If volume is insufficient extend observation; do not manufacture traffic. A100-case test suite or200-event pilot does not establish a population99% guarantee. Continue30-day operations evaluation required by the mission before broad24/7 claims.

## Groups and Status acceptance

Use one owner-controlled test group with participating controlled accounts, and a confirmed intended Status audience/account. Verify each supported group and account, not just labels. First verify read-only navigation/identity, then relevant group reply, then a clearly labelled newly authorized group publication. Check renamed/duplicate groups, membership/admin-only changes, caps, quiet hours and revoke/pause. Test supported Status text/image/video with exact media/caption and audience evidence; verify from a viewer where possible. Use the minimum real publications needed to cover distinct cases on a limited audience and spread schedule checks; do not generate bulk live posts. Cover interrupted upload and unknown receipt using synthetic tests before controlled device cases. Never replay the19 old uncertain media-Status actions to obtain a clean result.

## Workstreams

### WA-R01 — Evidence and supported account contract (P0)

Dependencies: none.

Features: Recovery reporting and reliability measurement.

Repair: Define supported package, signed-in account, device/app versions and shop binding. Capture privacy-safe per-event receipt/admission/preparation/effect/outcome timings and reasons; reconcile external test sender log with app journal, queue and native receipts. Keep repeated snapshots separate from unique events.

Exit gate: Independent sender log reconciles every controlled message; missed/late/held/failed/uncertain and unobserved intervals remain visible. Zero guessed identities; certify standard WhatsApp first; separately implement and verify Business support before claiming it.

### WA-R02 — Incoming coverage and missed-event recovery (P0)

Dependencies: WA-R01.

Features: Fresh incoming-message intake; Missed-notification fallback.

Repair: Reproduce the two missed unread messages. Distinguish absent platform notification, rejected structured payload, listener disconnect and admission failure. Verify324 accessibility fallback on device. Add bounded governed unread discovery where necessary with full live message, original conversation/account identity and safe deduplication across notification/accessibility/screen paths. Do not elevate preview/name text into owner-command authority.

Exit gate: Every controlled event is accounted for exactly once, including quiet/muted/absent notification paths within supported conditions. Every unread either enters verified handling or has an explicit actionable blocker; never silently mark read and lose responsibility. Real detection/recovery latency measured under load.

### WA-R03 — Useful replies and owner commands (P0)

Dependencies: WA-R02.

Features: Manager sender verification; Owner commands through WhatsApp; Commands through Amara Chat; Customer automatic replies; Correct-recipient reply delivery; Customer classification / factual grounding.

Repair: Fix owner salutation/command interpretation without relaxing consultation-reference requirements for customer answers. Implement deterministic read-only WhatsApp status and clear unsupported-command response. Test324 retained-origin change on actual reply. Correct stale drafts, bounded context, burst coalescing, media/caption context and factual answers. Verify originating account, full message and native send evidence.

Exit gate: Controlled manager command produces a useful status response; ordinary customer path completes independently. No wrong recipient, stale correction, invented price/stock/booking or false delivery. Group/customer/manager roles stay distinct. Model or provider failure retains responsibility without canned false success.

### WA-R04 — Pause, takeover, permission and duplicate safety (P0)

Dependencies: WA-R03.

Features: Duplicate suppression and uncertain sends; Owner pause and resume; Reply-delay configuration; Owner takeover during preparation; Contact permission controls; Protected/private inquiry handling; Business/tenant/account isolation.

Repair: Exercise stop immediately before act, owner reply during0/30/60-second waits, contact revocation, opt-out, account/shop switch, repeated identical text, multi-event bursts, notification duplicates, restart at claim/act/verify/finalize and uncertain receipts. Fix UI/setting acknowledgement and scoped checks where tests fail.

Exit gate: Zero unapproved, wrong-account, wrong-recipient or duplicate effects; no uncertain replay. Owner takeover and revocation suppress unsent work. Real setting persistence and grace timing proved. No overall score can override a failed safety case.

### WA-R05 — Groups: verify, listen, reply, publish (P0)

Dependencies: WA-R01, WA-R04.

Features: Group-management screen; Group identity verification; Group listening and replies; Group promotions / broadcasts.

Repair: Reproduce Check exact group/no send rejection; distinguish absent permission, stale identity and failed queue admission. Explain exact blocker and give working recovery. Verify stable group identity through rename/duplicate names, membership/admin-only/read-only changes. Test separate listening/reply/promotion permission, topic rules, current speaker context, schedule/cap/quiet hours, exact content and receipt per group.

Exit gate: No-send group check completes or returns accurate reason; controlled permitted group gets one relevant reply and one newly authorized campaign result. Revoked/read-only/ambiguous groups stay held. Resume/fresh campaign cannot replay uncertain historical work. Prove every configured supported group separately before broad enablement.

### WA-R06 — Status: text, image and video (P0)

Dependencies: WA-R01, WA-R04.

Features: WhatsApp text Status; WhatsApp media Status.

Repair: Inspect19 historical uncertain media-Status effects without replay. Diagnose media picker/next/editor/upload/verification from source and device. Test text plus each supported image/video format, caption/media binding, rights, audience, own account, schedules/caps, slow upload, timeout, network loss, duplicate selection and interrupted dispatch.

Exit gate: On explicitly scoped test audience/account, new text/image/video Status verified on own account with exact content and independent audience observation where available. Ambiguous verification remains uncertain; no automatic repost. Scheduled and manual paths each pass; no bulk public test spam.

### WA-R07 — Follow-ups, handoff and manager reporting (P1)

Dependencies: WA-R03, WA-R04.

Features: Follow-ups / client follow-through; Manager handoff / consultation answer; Saved manager updates; Daily/weekly manager summaries.

Repair: Fix no-result follow-up blocker and source/queue/scheduling identity; diagnose Saved updates unavailable. Test real eligibility, last incoming/outgoing, owner response, opt-out, quiet hours, bounded attempts, no useful follow-up and escalation. Complete named human handoff with accurate summary, original reference, acknowledgement, manager answer and final customer receipt. Test daily/weekly summaries and failure states.

Exit gate: A real controlled follow-up, handoff/acknowledgement/answer and summary complete to verified destinations. Waiting, unavailable and failed updates remain accessible. No silent closure, invented acknowledgement, repeated outreach or double-counted reports.

### WA-R08 — Quotes, bookings, reminders and aftercare (P1)

Dependencies: WA-R07.

Features: Quote workflow; Booking workflow; Meeting reminders; Aftercare.

Repair: Implement missing lifecycle pieces against authoritative business data: quote draft/revision/approval/expiry; availability, booking conflict/reschedule/cancel; exact due reminder; aftercare only after confirmed completion. Exercise these through Amara and WhatsApp using clearly labelled controlled scenarios, including missing data and rejection.

Exit gate: Each scenario is tied to source record and owner approval where required; authoritative state and customer message agree. Changed/cancelled/deleted records suppress stale reminders. No test order is reported as real revenue; no invented completion or appointment.

### WA-R09 — Device stability, wake and recovery (P0)

Dependencies: WA-R04.

Features: Process restart / data continuity; Sleep / wake / secure-lock handling; Accessibility stability; Health monitoring and diagnosis; Business hours / timezone /24-hour coverage.

Repair: Reproduce accessibility destroy/rebind cycles and false phone-access prompts. Fix state reporting and bounded safe recovery. Supervise genuine inbound/scheduled-work wake from screen-off, battery saving, offline/reconnect, reboot/update, app/process termination, storage pressure, keyguard and competing background work. ADB wake is not success evidence. Verify data/receipt continuity beyond1250 metadata keys.

Exit gate: Phone wakes for eligible work, verifies target and records result; secure lock gives honest owner-unlock blocker. Native access remains stable or promptly alerts with responsibility retained. Real overdue work is prioritized without starving or interrupting in-flight effects. Backup/restore and update retain scoped permissions and transaction evidence.

### WA-R10 — Independent acceptance, ratings and soak (P0)

Dependencies: WA-R05, WA-R06, WA-R07, WA-R08, WA-R09.

Features: Recovery reporting and reliability measurement.

Repair: Rerun every audit feature through real Amara UI; reconcile controlled and natural pilot cases independently, inspect answer usefulness and receipts. Publish per-feature score and blockers after each exact build. Perform7-day scoped soak, then30-day operations evaluation with coverage gaps and incidents reported.

Exit gate: Each claimed9/10 feature meets its functional, safety, recovery, device and measurement gates. NT never becomes a pass from code coverage. No pooled average can hide group/Status failures, and no24/7/mission-complete claim before the original mission gates are satisfied.

## Release and test loop

For each narrow correction: reproduce from current source/device evidence; write observed fixture and behavioral/negative tests; implement in canonical committed source or an isolated worktree when validation is active; run focused tests; integrate committed source; assign new versionCode; run the repository full validation; assemble continuity-signed release, archive manifest/source/toolchain/lock/DEX/ABI/certificate and exact APK hash. Install exact bytes under standing authorization after quiet/no-in-flight checks. Preserve owner state, queue, permissions and uncertain receipts; verify installed hash and broader data continuity. Reporting remains enabled and may backfill historical publication digest/age reports; YouTube remains disabled/UNKNOWN. TPS remains unchanged unless explicitly in scope.

Run supervised tests through Amara's real Chat/Settings and real WhatsApp conversations, not shell-injected fake callbacks or manual sends presented as Amara. Pause new scheduling during UI inspection; expire/release hold deliberately and re-read foreground before every input. Let in-flight external effects finish. An automatic duplicate/uncertain hold is not grounds for bypass. Record per test: source/build/artifact, exact scenario, original event/account/scope binding, timings, expected outcome, actual UI and ledger state, verified/native evidence, independent source/viewer check, fail/hold/unknown reason and whether a send occurred. Keep private bodies/numbers outside Git. Update STATUS.md and tasks.json together after every meaningful result; maintain this JSON and the original audit without rewriting history.

## Known prerequisites and blockers

- Sanaa One is the manager. The owner subsequently supplied a separate +243 sender for one controlled build328 probe; its exact input/greeting reply and local Sent status were matched in WhatsApp. Further controlled inquiries, takeover tests and receiver-side delivery checks remain pending. Owner is sleeping and requested no further questions; continue source/native testing and retain these gaps. Do not relabel the manager or fabricate customer traffic.
- One controlled group and independent group participant are needed for group cases. Confirm which existing group is owned for testing rather than broadcasting to the487-entry directory.
- Confirm the intended Status account/audience for publication tests; a general feature request does not identify which audience is meant. Use existing authorized account scope when verifiable.
- Booking, quote and aftercare cases need real authoritative records or explicitly identified test records isolated from production reporting. No fabricated revenue, appointments or claimed completions.
- Secure keyguard requires owner unlock; do not bypass. Account/app switches, platform UI changes and missing subscriptions/services may block particular certification.

Coding, synthetic failure tests, UI fixes, fixture preparation, source review and release preparation continue while these external prerequisites are missing. Track exact affected gate and next action; do not halt all work or ask repeatedly for information already supplied.

## Evidence and timing

Baseline evidence: [35-feature audit](evidence/bp24/whatsapp-feature-ratings-20261029.md). Machine-readable workstreams and dependencies: [whatsapp-repair-plan.json](whatsapp-repair-plan.json). Existing G0–G5 verification gates and7-/30-day operational requirements remain authoritative. Re-rate only after fresh evidence; keep old score and reason alongside the new score. No reliable completion date is assigned before reproductions and external test prerequisites; functional fixes are separate from elapsed soak requirements.
