# BP-21b — Reliability correction supersession

Owner: engineering agent. Reviewer: independent inspection of BP-21 implementation.
Baseline: isolated canonical branch `mission/bp21-measurement`, `c040bd4`.
Status: TESTED (unit only). Parent: BP-21. Follow mission AGENTS.md for code changes.

## Behavior and scope
A reviewer can correct the same original measurement more than once. Only the
latest correction of that original may affect reported reliability. Earlier
corrections and original events remain available for audit. Supported: local
measurement reports for one scope; no new business authority or live capability.
No sending, posting, learning promotion, device installation or UI change.

## Contract and design
Inputs are existing opportunity events and append-only reviewer corrections.
Group corrections by original event ID; choose latest by timestamp, then rowid.
Replace each original once with its effective correction. Count all correction
rows as restatements. Do not change schema, retention, identity, permissions,
grace period, SideEffectRunner, queue behavior or canonical receipts.
Files: SalesPilotLedger.kt and MeasurementLedgerTest.kt in isolated worktree.
A stale VERIFIED correction must not survive a later FAILED correction and
inflate attempted/dispatched counts. Equal timestamps use insertion order.
Reports remain retrospective restatements, not historical as-of snapshots.
Rollback: revert patch without deleting measurement rows. No migration required.

## Acceptance and evidence
Behavior tests cover VERIFIED→FAILED and FAILED→VERIFIED repeated corrections,
equal timestamps, cross-original isolation, immutable original history and full
restatement count. Run ledger and intake/coverage regressions. Unit evidence only;
device/pilot reliability remains UNCERTAIN. No external actions are authorized
by this task. Integration awaits review of the whole isolated branch.

## Review denominator hardening
Multiple reviews of one opportunity are not independent samples. Count only its
latest review (timestamp then rowid) in quality accuracy and Wilson interval;
retain all raw reviews, expose review_records, and distinguish incorrect from
critical_defects (only explicit critical-defect labels). Tests must show repeated
reviews cannot inflate n, a later negative review replaces a positive label,
and a noncritical error does not become a critical incident.
