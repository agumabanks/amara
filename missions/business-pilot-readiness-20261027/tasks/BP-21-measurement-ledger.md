# Task specification — BP-21 Measurement events and evidence ledger

Task ID/title: BP-21 — Measurement events and evidence ledger
Accountable owner: UNASSIGNED (engineering execution recorded by agent on 2026-10-27)
Source baseline: canonical `d04b7446cae94f5ee1fe4bf4a74eb1534a8db261`; isolated branch `mission/bp21-measurement`
Status: IN_PROGRESS → TESTED (unit). Device/pilot verification NOT_STARTED.
Reviewer: Independent measurement reviewer; owner for pilot scope

## Behavior and scope

User/business scenario and problem:
The app records activity events, but reports cannot prove a trustworthy denominator. Retries, restarts, late verification and owner takeover can make one inbound inquiry look like several replies or disappear from the denominator. The owner needs funnel counts, p50/p95 timing, quality-review results and confidence intervals that reconcile to retained events.

Exact supported scope:
- A local-only, append-only opportunity ledger in the existing `amara_sales_pilot.db` (no new database, no duplicate store).
- Stable `opportunity_id` per business scope + original inbound work key; retries share it.
- Documented exclusion reasons (SPAM, DUPLICATE, OPT_OUT, OUT_OF_SCOPE, SYNTHETIC); excluded opportunities remain counted.
- Append-only corrections that supersede a prior event without deleting it.
- Quality reviews keyed to the opportunity, with rubric version, reviewer reference and critical-defect flag.
- Matured-cohort funnel, p50/p95 latency, Wilson 95% interval, per-build linkage, synthetic-record separation.
- WhatsApp inquiry coverage integration: an opportunity is opened at the original inbound timestamp and marked verified/uncertain/failed/handoff/owner-handled at the existing coverage lifecycle points.

Unsupported scope and owner-visible explanation:
- No live pilot data is created by this task. Unit fixtures are synthetic and labelled.
- Opportunities blocked before `ClientInquiryCoverage.observed` (for example queue admission failure before reply preparation) are not yet captured. Such work remains missing from this ledger and is shown as a blocker, not counted as success.
- No external export, backend aggregation, dashboard or automatic claim is included.
- No correctness score is claimed without independent quality reviews.

Concrete positive examples and expected outputs:
1. One inbound inquiry with three send attempts and one verified reply reports `total=1`, `verified=1`, not `verified=3`.
2. A late correction from VERIFIED to FAILED leaves both rows, reports the corrected state, and increments `restatements=1`.
3. An opportunity with only ELIGIBLE after its deadline is reported as `missing_observation=1`, never as success.
4. A synthetic fixture is excluded from the default report and can only appear with `include_synthetic=true`.
5. Quality reviews 9/10 correct produce rate 0.90 and a Wilson interval that includes 0.90 and excludes 1.0.

Concrete refusal/failure examples and expected behavior:
- Free-form customer text in `outcome`, `reason_code`, `critical_defect` or `notes_code` is rejected by the code-point allowlist.
- Excluding with an undocumented reason is rejected.
- Correcting an event that does not belong to the opportunity is rejected; the original event remains unchanged.
- A report for another business scope never includes the first business's opportunities.
- When the ledger cannot be written, the inquiry path continues but the failure must be observable; the reply is never upgraded to measured success.
- No event can be rewritten or deleted through the API.

Dependencies and assumptions requiring evidence:
- BP-01 provenance review remains open; this ledger runs only against the canonical source.
- BP-02 signed pilot scope is blocked; no live pilot cohort exists.
- Device integration, process-death recovery and dashboard evidence require a forward build and install authorization.

## Contract and design

Inputs, authoritative facts and validity:
`scope` (verified business scope), `workKey` (original inbound/work identity), `workflow`, `eligibleAt` (original inbound time), optional `deadlineAt`, `cohort`, `contractVersion`, `buildCode`, `deviceClass`, `synthetic`.

Business/account/recipient identity and allowed destinations:
`scope` is hashed with the existing per-install salt before storage. No phone number, contact name, chat body, token or credential is stored. `opportunity_id` is derived from the salted scope + work key, so cross-business work keys cannot collide.

Permissions, consent, exact approval and grace behavior:
Measurement is observational. It cannot grant permission, approval or grace. `OWNER_HANDLED` and `BLOCKED` are dispositions, not delivery proof.

State machine/checkpoints, side effects and completion proof:
Opportunity opened (ELIGIBLE) → admission → attempt(s) → dispatch → verified/uncertain/failed/owner-handled/blocked. Events are append-only. Completion proof is the retained event sequence plus the report reconciliation. There is no external side effect.

Cancellation/opt-out/owner takeover/pause:
Recorded as `EXCLUDED` with OPT_OUT, `OWNER_HANDLED`, or `BLOCKED` reasons. The original eligible record stays. A later correction appends.

Idempotency, uncertain outcomes and recovery boundaries:
Unique `(scope, workKey)` opportunity. Unique event identity `(opportunity_id, kind, attempt_id, outcome, reason_code)` prevents duplicate rows from repeated calls. A new attempt id is a new attempt under the same opportunity. Uncertain outcomes are retained and never auto-promoted or replayed.

Data schema, migration, retention, export and deletion:
`amara_sales_pilot.db` schema v1 → v2 adds `opportunities`, `opportunity_events`, `opportunity_corrections`, `quality_reviews`. Existing `events` rows are preserved. No destructive migration. Retention remains the existing 14-day detail window plus the 100k row cap; pilot aggregates must be exported before pruning. This task does not change retention.

Components/files and existing consumers affected:
- `app/src/main/kotlin/co/sanaa/agent/core/SalesPilotLedger.kt` (schema + APIs + report).
- `app/src/main/kotlin/co/sanaa/agent/core/ClientInquiryCoverage.kt` (lifecycle hooks).
- `app/src/test/kotlin/co/sanaa/agent/core/MeasurementLedgerTest.kt` (new).
- Existing `SalesPilotLedgerTest` and `ClientInquiryCoverageTest` are regression boundaries.
- Existing `record()` event ledger behavior and `counts()` semantics are unchanged.

UI language, accessibility and performance budgets:
No UI in this task. Report is JSON for later owner views. Ledger writes are bounded synchronous SQLite appends; no network or model call. Unit timing only; no device latency claim.

Threat/abuse cases and hard enforcement outside prompts:
- Customer text cannot become a code or instruction.
- Cross-scope reads are filtered by the salted scope id.
- Synthetic fixtures are flagged at insert and excluded by default.
- Corrections and reviews are append-only; no update/delete API.
- A report without matured observations is marked immature, not successful.
- No model or free-form agent may write an outcome without a code-point-validated value.

## Learning and measurements

Eligible opportunity and matured outcome definition:
Eligible = opportunity opened at original inbound/due time and not documented-excluded. Matured = `deadlineAt` (or eligible + maturity window) ≤ report cutoff. Outcomes: verified, uncertain, failed, blocked, owner-handled, pending, missing observation.

Events/IDs, quality labels and evidence lineage:
`opportunity_id`, `event_id`, `attempt_id`, `transaction_id`, `evidence_ref`, `rubric_version`, `reviewer`. Build code is stored at opportunity creation. Corrections reference `supersedes_event_id`.

Relevant lesson/fact versions; adaptation authority; holdout strategy:
`contract_version` records the workflow contract used. No learning candidate; no adaptation authority is granted.

Metrics and predeclared thresholds; unavailable evidence:
Funnel counts, p50/p95, Wilson 95% for verified proportion and quality acceptance. Predeclared pilot thresholds remain in METRICS.md and are not asserted by this task. Missing observation is reported explicitly.

## Acceptance and release

Behavioral unit/integration cases with exact expected results:
1. Retries: 3 attempts + 1 verified → total 1, attempted 1, verified 1.
2. Correction: original VERIFIED row retained, corrected FAILED latest, restatements 1.
3. Exclusions: SPAM visible as excluded/1, eligible/0, reason retained; invalid reason throws.
4. Missing observation: matured ELIGIBLE-only → missing_observation 1, verified 0.
5. Synthetic: default report excludes; include flag includes; synthetic flag retained.
6. Quality: 9/10 reviews → 0.9 with Wilson interval containing 0.9 and below 1.0.
7. Latency: 1000/2000/3000 ms → p50 2000, p95 3000.
8. Isolation: same work key under two scopes remains two opportunities; scope report excludes the other.
9. Migration: a v1 database with an existing event opens as v2, keeps the event, creates the new tables.
10. Allowlist: free-form outcome/reason/notes rejected.
11. Coverage integration: observed → opportunity ELIGIBLE at original time; answered → VERIFIED; awaitOwner → HANDOFF_PENDING; stop → OWNER_HANDLED; hold → BLOCKED.
12. Restart: close/reopen keeps opportunity and events.

Negative/regression cases and existing routes protected:
- Existing `SalesPilotLedgerTest` (5 cases) and `ClientInquiryCoverageTest` (9 cases) must still pass.
- `SideEffectTransaction`, grace, approval, replay and uncertain-receipt behavior are not modified.
- No message is sent by measurement code.

Controlled device cases and independent outcome evidence:
NOT_STARTED. Requires a forward build, install authorization, a quiet window and a consented test contact. Code and unit tests are not device or pilot proof.

Pilot cohort, sample/window, quality reviewer and owner acceptance:
No pilot cohort yet. The first intended lane is WhatsApp inquiry → human handoff under a signed BP-02 manifest. Minimum sample rules remain those in METRICS.md.

Source manifest, build/signer/APK/device identities:
Branch commit to be recorded after tests. No APK built or installed by this increment. Installed phones remain OPPO 311 / TPS 298.

Rollback/canary plan and preservation of receipts/settings/holds:
Code rollback is a revert of the ledger commit. Schema v2 is additive; existing v1 tables and rows remain. No data clear. If a defect is found after forward install, disable the write hooks (feature flag follow-up) while retaining rows for reconciliation; never delete evidence.

Remaining blockers, responsible person and next action:
- BLOCKED: owner-signed BP-02 scope and installation authorization for device evidence.
- GAP: pre-admission blocked opportunities are not yet recorded; next increment should create the opportunity at the earliest durable inbound point (WhatsApp intake) and carry the ID into admission.
- Next: independent code review, then integrate into the canonical branch only after the concurrent WhatsApp work is quiescent.
