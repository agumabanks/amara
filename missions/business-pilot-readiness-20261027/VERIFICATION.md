# Verification and release gates

## Evidence levels

DESIGNED: contract only. IMPLEMENTED: source exists. TESTED: automated and adversarial checks pass. DEVICE_VERIFIED: exact installed artifact passed controlled real UI tests. PILOT_VERIFIED: eligible business opportunities meet measurement gates. ACCEPTED: owner/reviewer signs scoped certificate. No level implies the next; unavailable external services remain BLOCKED, not passed.

## Required matrix

| Area | Automated / controlled cases | Device / pilot evidence |
|---|---|---|
| Setup/memory | Missing/contradictory fields, revision, stale facts, offline lookup, business switch, revoked consent, import/export and migration | Owner completes five archetype setups; timed lookups; no cross-business context |
| Content/language | Fact grounding, price/currency, restricted claims, French/English/code-switch, duplicate variants | Fluent review and owner-approved drafts; actual renderer output inspected |
| Every outbound route | Missing/wrong/expired/revoked approval, edited content/media, wrong account/contact, pause immediately before act, owner replies during grace | Native identity and exact-result evidence; no unapproved effect; timestamped tap/transaction trace |
| WhatsApp/Instagram inquiry | Cold start, ambiguous names, unreadable/stale thread, multiple inbound, supplier offer, quote promise, opt-out | Consenting source/recipient devices; useful first response and correct thread independently checked |
| Handoff | Missing staff, backup, incorrect number, no acknowledgement, network loss | Named staff receives accurate summary and acknowledges; unresolved work remains visible |
| Bookings/aftercare | Conflict, cancellation, reschedule, DST/leap day, client deletion, no completion evidence | Authoritative source agrees; exact reminder/feedback recipient verified |
| YouTube policy | Every text surface; deep/encoded/bare URLs; comments; notice variants/OCR/unreadable screen; notice-save failure; release; removed variants; cross-phone race | Link-free new content only under authorized supervised scope; simulated notice halts with screenshot/text report; zero owner-only taps |
| Publishing | Media/caption binding, current account, missing rights, import lag, lost network, interrupted dispatch, process death | Exact own-channel post independently observed; uncertain content never replayed |
| Measurement | Retries, late verification, missing intervals, exclusion changes, cohort cutoffs, report reconciliation, known dataset expected totals | Independently reviewed exports reproduce report; original and restated results retained |
| UI | Slow reads, concurrent writes, failure/timeout, cached stale status, narrow screens, large text, screen reader | Profile/release traces; 30 cold/100 warm timings; representative nontechnical user tasks |
| Operations/privacy | Full storage, reboot, upgrade, log rotation, revoked tokens, expired leases, backup/restore, deletion, redaction and prompt injection | Device inventory, signed build, exact hashes, bounded soak, access review and data-owner sign-off |

For each supported channel certify account type, format, app version, OS and device. Include disconnected Accessibility, low battery, slow/offline network, owner activity, time changes, non-default timezone and external app UI changes. Platform updates invalidate affected certification until a bounded recheck passes.

## Regression boundaries

Run meaningful module tests plus integrated Android and Flutter checks required by the release. Preserve existing WhatsApp, TikTok, X/other enabled paths, grace periods, approvals and SideEffectRunner semantics. Record pass/fail/error/skip counts and test source revision. Tests cannot prove platform policy compliance, message usefulness or recipient delivery without the separate evidence above.

## Gates

G0: source/device provenance + pilot consent + approved scope.
G1: setup, identity, scoped memory, restrictions, approval and measurement negative tests.
G2: controlled device tests on consenting accounts; receipts reconcile; security/data review; owner accepts enablement.
G3: constrained live pilot with monitored approvals and staffed handoff. Add a lane only after its own G2.
G4: measured cohort and soak thresholds met; independent quality review; no unresolved critical incident; scoped certificate signed.
G5: production distribution, operational support, retention and rollback reviewed; agree any move to grace-period operation. Pilot elapsed time alone does not authorize expansion.

When blocked, record exact reason, capability impact, accountable owner and next check. Provide a safe disabled/draft-only state. Do not substitute mocks for missing live proof or force a new public post over a policy warning.

## Employee and learning hardening matrix

- BP-30/BP-33: complete task contracts and cross-stage journey tests, unsupported requests, cancellations, owner takeover and truthful completion evidence.
- BP-31/BP-32: observed UI drift, expired login, device/process/network loss, missing heartbeat, fenced takeover, multi-device account races, seven-day then thirty-day scoped operation; no duplicate side effects.
- BP-34: reconcile heuristic action success with canonical receipts and independent quality; test uncertain outcomes, poisoned text, missing labels, consent revocation, conflicting corrections and tenant isolation.
- BP-35: Groq diagnoses from real cited evidence; reject fabricated/unsafe hypotheses; assess against independently labelled held-out incidents.
- BP-36: fixed unseen evaluation sets, shadow mode with zero effects, approved canary, automatic quarantine on safety regression, known-good rollback and crash/restart recovery. Test model/provider failure without modifying live rules.
- BP-37: next-task correction uptake, stale/expired memory, backup restore, multi-language corrections, low-latency scoped retrieval and revoked-lesson suppression.
- BP-38: reproduce before/after comparisons; verify owner can inspect/reject/revert learning; no improvement claim for incomplete, biased or inconclusive data.

Critical learning or employee-operation incidents block certification even when a pooled completion target passes. The original G0–G5 gates still apply.
