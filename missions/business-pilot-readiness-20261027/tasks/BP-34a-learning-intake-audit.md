# Task specification — BP-34a Learning intake audit

Parent task: BP-34 — Learning intake and trustworthy operational outcomes
Accountable owner: Engineering agent; independent reviewer UNASSIGNED
Source baseline: `/tmp/opencode/amara-bp21` at `c040bd4` (canonical `d04b744` + BP-21/21a)
Status: IN_PROGRESS — audit slice only. No learning behavior changed.
Dependencies for implementation: BP-04 scoped business context, BP-22 privacy
contract, BP-30 task contracts, owner consent for any live learning.

## Behavior and scope

User/business scenario and problem:
Amara already records actions, patterns, skills and recovery experience. The
mission must not promote heuristics, guesses or cross-business data into
executable guidance. Before adding a unified intake, the existing stores and
consumers must be mapped so a new layer does not duplicate or launder them.

Exact supported scope of this increment:
- Read-only source audit of `LearningLoop`, `LearningDatabase`,
  `RecoveryExperience`, `MemoryBackupManager`, `MemorySnapshotCodec`,
  `LearningOutcomePolicy` and their consumers.
- Trace how a work result becomes `success`, a pattern, a skill score, a routine
  suggestion, a scheduling factor or a recovery strategy.
- Identify tenant, consent, provenance, retention, poisoning and rollback gaps
  with file references.
- Propose one bounded next code increment with tests.

Explicitly out of scope:
- No change to learning, work selection, recovery, backup or dispatch behavior.
- No new database or migration.
- No device or pilot claim.
- No model training or prompt change.

## Acceptance for the audit slice

1. Every existing learning/adaptation store and consumer is named.
2. Every path that can turn an operational result into reusable guidance is
   traced to its success label.
3. Cross-business, cross-build, consent, poison-text and retention gaps are
   listed with severity and exact source references.
4. The report distinguishes verified evidence, heuristic labels and unavailable
   proof.
5. A concrete first implementation slice has testable acceptance cases and a
   rollback plan.

## Next implementation slice (proposed, not started)

Create one scoped `LearningIntake` that accepts only coded outcomes with
business/account/build/language/contract versions and evidence references, maps
VERIFIED / UNCERTAIN / FAILED / BLOCKED without promoting guesses, and rejects
free-form customer text. It must not alter permission, approval, policy holds or
replay behavior. Proposed tests: cross-business isolation, uncertain outcome,
poisoned text, conflicting owner correction, missing evidence, scope switch,
restart and import-from-backup isolation. Offline → shadow → canary → promotion
and rollback remain required before any live effect.

## Blockers

- BP-04/BP-22/BP-30 are not implemented, so a scoped intake has no authoritative
  business context, privacy contract or task contract to bind to.
- No owner-signed pilot scope (BP-02), so no live learning cohort exists.
- An independent reviewer is required before any learned rule can be promoted.

## Rollback

The audit changes no code. The proposed slice must be feature-flagged off by
default and revertible without deleting retained observations or receipts.
