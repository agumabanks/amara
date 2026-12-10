# Task specification — BP-21a Pre-admission inquiry measurement

Parent task: BP-21 — Measurement events and evidence ledger
Accountable owner: Engineering agent; independent measurement reviewer UNASSIGNED
Source baseline: `/tmp/opencode/amara-bp21` at `18a4be754740083c0c6f94ab7c2ec4dfecfc1beb`
(canonical `d04b7446cae94f5ee1fe4bf4a74eb1534a8db261` + BP-21)
Status: IN_PROGRESS → TESTED (unit). Device/pilot verification NOT_STARTED.
Commit: `c040bd4` on `mission/bp21-measurement` in `/tmp/opencode/amara-bp21`.
Evidence: `evidence/bp21/pre-admission-evidence.md`.

## Behavior and scope

Problem:
BP-21 opens an opportunity inside `ClientInquiryCoverage.observed`, which runs
only after the inbound work has been admitted and the reply path starts. A
message that is paused at intake, has an unresolved target or is rejected at
queue admission never reaches that point, so it disappears from the denominator.
That inflates apparent reliability and hides lost inquiries.

Exact supported scope:
- Open one opportunity at the earliest durable direct-WhatsApp intake point in
  `InboundWorkProposer.offerWhatsApp`, immediately after `WhatsAppIntakeStore`
  retains the notification.
- Only for direct (non-group) notifications that the parser accepts as
  conversational and only when a signed Terminal shop scope hint exists.
- Original eligibility time is the inbound message timestamp when present,
  otherwise the notification observation time.
- Record an observable disposition at that point:
  - `BLOCKED / AUTOMATION_PAUSED` when replies are paused;
  - `BLOCKED / UNRESOLVED_TARGET` when the target is missing, `WhatsApp` or
    `Unknown`;
  - `DEFERRED / QUEUE_CAPACITY` when the work queue defers for capacity;
  - `BLOCKED / QUEUE_CAPACITY` when the work queue rejects for capacity;
  - `ADMITTED / QUEUE_ACCEPTED` or `ADMITTED / QUEUE_RECORDED` when accepted.
- Later `ClientInquiryCoverage` events attach to the same opportunity because the
  key is the same `wa-inbound:<hash>` work identity and the same scope.

Unsupported scope and refusal behavior:
- No customer content, name, phone number, message body or raw error is stored;
  only the existing salted hashes and bounded codes.
- No send, retry, approval, permission or grace behavior changes.
- Group messages are not part of the direct-inquiry denominator in this
  increment; they remain a separate future workflow.
- Owner-archived chats return before measurement and are not counted as new
  opportunities; archived replay must not inflate the denominator.
- Notifications that are status/transport/owner echoes are not inquiries and are
  not opened.
- If the scope hint is blank, no opportunity is opened; those messages remain
  outside the denominator and must be visible as an unconfigured-state gap.
- When the ledger cannot be written, intake continues normally and the failure is
  contained; it must never block a reply or be reported as success.

## Contract and design

State and transitions:
`intake observed → (paused | unresolved target | queue deferred | queue rejected
| admitted) → coverage observed → attempt/delivery/handoff`.
Events are append-only; the report counts the single opportunity, not events.

Identity and isolation:
`(scope, intake id)` is unique. The same work identity under another scope is a
different opportunity. The scope comes from the signed Terminal identity hint,
the same authority already used for intake events; it does not grant permission.

Idempotency:
Replayed notifications reuse the same intake id and therefore the same
opportunity. Repeated identical dispositions are suppressed by the existing
unique event identity index.

Data and retention:
No schema change. Opportunity and event rows follow the existing BP-21 retention
and append-only rules. Existing `events`, `WhatsAppIntakeStore` rows and
`ClientInquiryCoverage` rows are untouched.

Components:
- `app/src/main/kotlin/co/sanaa/agent/core/work/InboundInquiryMeasurement.kt` (new).
- `app/src/main/kotlin/co/sanaa/agent/core/work/InboundWorkProposer.kt` (minimal
  hooks; preserve existing order and returns).
- `app/src/test/kotlin/co/sanaa/agent/core/work/InboundInquiryMeasurementTest.kt`.
- Regression boundaries: `MeasurementLedgerTest`, `ClientInquiryCoverageTest`,
  `SalesPilotLedgerTest`, `InboundAdmissionBacklogTest`, full Android suite.

## Acceptance cases

1. Direct conversational notification with scope hint → one opportunity at the
   original message time.
2. Same notification replayed → still one opportunity.
3. Paused intake → opportunity retained with `BLOCKED / AUTOMATION_PAUSED`;
   matured report shows `blocked=1`, `verified=0`, `missing_observation=1`.
4. Unresolved target → `BLOCKED / UNRESOLVED_TARGET`, not success.
5. Queue deferred → `DEFERRED / QUEUE_CAPACITY`, not blocked and not verified.
6. Queue rejected → `BLOCKED / QUEUE_CAPACITY`.
7. Accepted → `ADMITTED / QUEUE_ACCEPTED`; a later coverage `observed` +
   `answered` still reports `total=1, verified=1`.
8. Group notification → no direct-inquiry opportunity.
9. Status/owner echo (`Sending …`, non-conversational) → no opportunity.
10. Blank scope hint → no opportunity; no unscoped ledger row.
11. Scope switch → two isolated opportunities, no cross-scope report leakage.
12. Ledger failure → helper returns no ID and does not throw into intake.

## Measurement and release

- Unit tests prove local behavior only. No APK, install, device or pilot claim.
- Rollback is a revert of this commit; no schema migration, so existing rows stay
  readable.
- Device evidence requires the BP-01 forward build and owner authorization; it is
  explicitly NOT_STARTED.
- The first live cohort remains blocked on BP-02 signature.
