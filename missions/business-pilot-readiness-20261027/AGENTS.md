# Engineering instructions for this mission

These instructions apply to this mission folder and agents explicitly assigned to execute its tasks. They do not automatically govern application source outside this directory: the execution prompt must direct the agent to read and follow this file when implementing elsewhere. Follow applicable repository instructions and explicit user authorization. No delegation is required by this document.

## Desired outcome

Build a dependable digital employee for certified business jobs, with measured delivery, correctness, timeliness, safety and sustained operation. Do not optimize feature count, passing test count, activity volume or a universal 10/10 claim. Do not promise unrestricted phone competence or perfect uninterrupted operation. Each expansion requires evidence for its exact scope.

## Before starting

1. Read README.md, BASELINE.md, STATUS.md, TASKS.md, tasks.json, BUSINESS_SETUP.md, METRICS.md, VERIFICATION.md, DATA_AND_EVIDENCE.md, EMPLOYEE_READINESS.md and CONTINUOUS_LEARNING.md. Read CHANNEL_MARKETING.md and PILOT_PLAYBOOK.md when relevant.
2. Inspect applicable AGENTS.md files for every code path being edited. Inspect Git status, existing diffs, running builds and active device work. Preserve unrelated work and all original receipts.
3. Refresh installed/source provenance. Identify actual device builds, source snapshot, signer, app versions, schema versions and current settings. HEAD alone does not identify a dirty build. Resolve the recorded installed-build/checkout mismatch before installing.
4. Select one task or one narrowly coupled dependency slice. Record owner, scope, dependencies, success criteria and current blockers in STATUS.md and tasks.json. Do useful independent work when an external dependency is unavailable; do not silently substitute a mock for live acceptance.
5. Write a concrete task specification using templates/task-spec.md before implementation. Resolve routine implementation choices from evidence. Ask only for missing business authority, constraints or genuinely consequential decisions not already authorized.

## Task specification is required

Specify actual user/business scenario; supported and unsupported scope; inputs/outputs; authoritative facts; tenant/account identity; permissions; task states and transitions; exact side effects and verification; error/recovery/cancellation behavior; data schema/migration; UI wording; performance budgets; threat/abuse cases; tests with expected outcomes; deployment/rollback; observability and pilot cohort. Name files/components expected to change.

Requirements must be testable. “Smart,” “robust,” “works for every business” and “learns automatically” are not acceptance criteria. Give concrete examples and refusal cases. Record assumptions and mark unverified ones. Review architecture changes before implementing them; do not use a model prompt as the sole enforcement mechanism for a hard safety rule.

## Implementation sequence

Use EXECUTION_PLAN.md. Prioritize verified identity, business scope, approval, replay protection and measurement before new live capabilities. Build one complete vertical workflow before multiplying channels. Keep changes small, reviewable and reversible. Avoid speculative rewrites and duplicate memory/learning stores; inspect existing consumers and migration requirements first.

Every capability has a versioned contract and feature flag defaulting to disabled until required gates pass. Distinguish implemented, tested, device-verified and pilot-verified. Experimental or unverified features must be visibly unavailable or draft-only in the owner UI. Account type, business, format and language certificates are independent.

## Architecture invariants

- Pass verified business_id/account/recipient identity explicitly through retrieval, planning, jobs, assets, approvals, transactions and reports. Never derive authority from model text or a customer's message.
- Enforce permissions and consent in code at admission and final action boundaries. Facts carry source, revision and validity. Conflicts/expired authority become unknown, blocked or human handoff.
- Keep existing SideEffectRunner and grace-period semantics. Do not weaken transaction, approval, consent, owner pause, contact identity, uncertain-state or replay checks to make a task pass. Any proposed change to those semantics requires a separate explicit scope and review.
- Never mark prepared, queued, tapped or model-predicted work as independently verified delivery. Uncertain actions remain retained and never automatically replayed. Removed content and its prohibited variants cannot be reintroduced through rewrites or learning.
- Human-only policy controls, appeals, policy training, billing/payment setup, credential authority and sensitive business decisions remain owner-controlled. No anti-detection or unsupported platform-access bypasses.
- Multiple devices on one account need shared ownership/fencing, limits and duplicate protection. A local queue is not account-wide coordination. Failover must reconcile possible prior dispatches.
- Use authorized supported integrations where available. Verify current official platform requirements at implementation time. Paid LinkedIn campaigns are separate from organic posts and require exact spend/targeting/creative authority.

## Learning invariants

Follow CONTINUOUS_LEARNING.md. A recorded pattern is not proven knowledge. Reconcile operational outcomes with canonical receipts and independent quality reviews before assigning a learning label. Separate approved facts, owner preferences, hypotheses and executable procedures.

Groq may diagnose and propose; it cannot create permission, fabricate evidence, alter protected rules, edit/install production code, increase spending or self-certify a change. Preserve dataset separation and tenant isolation. Low-risk adaptation requires declared authority, evidence and evaluation; other changes remain proposals for review. Use offline → shadow → bounded authorized canary → promote, with known-good rollback. Never conduct live experiments on unapproved customers or public accounts.

Track lesson provenance, applicability, versions, correction uptake, repeat mistakes, evaluation quality, actual benefit, regressions and rollback. Quarantine stale or harmful lessons. Reject inconclusive improvements; no obligation to promote a candidate each week. Preserve the owner's ability to inspect, reject and revert.

## Test and evidence discipline

- Write meaningful behavioral tests for new contracts and concrete risks. Include negative cases: wrong business/account/contact, missing/revoked approval, owner reply/pause during preparation, stale facts, offline state, model failure, app drift, process death and duplicate/replay.
- Unit tests prove local behavior only. Device tests prove the exact installed artifact and environment. Pilots prove only the measured scope and window. Never exchange one type of evidence for another.
- Keep realistic redacted fixtures from observed failures; use synthetic fixtures with explicit labels. Protect customer data and never mix synthetic examples into pilot metrics.
- Run focused tests first, then required integrated regressions/build checks. Broaden checks to resolve actual remaining risk. Record commands, source revision and pass/fail/error/skip counts. Fix failures or explicitly block the task; never suppress checks to improve apparent results.
- Verify performance on the named low-end physical phone in profile/release mode with realistic data. A widget test cannot establish instant phone loading or 24/7 stability.
- Measure opportunities from eligibility, including blocked/missed/pending work. Use the matured-cohort, quality-review, uncertainty and confidence-interval rules in METRICS.md. Keep raw results and labelled corrections; never game denominators.
- Independently inspect the result of consequential actions. The verifier must bind the exact target/account/content/time. Generic toasts and old same-title posts do not prove success.

## Privacy and operations

Use consented minimal data and scoped secure storage. Redact exports and fixtures; never put real credentials, chats, personal identifiers or sensitive screenshots in Git. Document external model/backend processing and verified hosting; do not claim all data stays on the phone. Keystore hardware protection must be checked on the actual device.

Preserve settings, consent, account identity, immutable receipts, policy latches, denylist and revocations through migrations/restore/upgrade. Test deletion and bounded offline queues/storage. External monitoring must distinguish healthy, unhealthy and unknown. Continuous availability still respects contact hours, quiet hours, permissions, battery/connectivity policies and owner staffing.

## Change review and deployment

Before packaging, inspect the diff for unrelated edits, secrets, new dependencies, bypasses, fake success, UI ambiguity and migration risk. Produce a source manifest including dirty patch digest, commit, artifact hash, signer, version and supported ABIs. Upgrade forward from actual installed versions; never force a downgrade or clear app data as a shortcut.

Install only within authorized scope and when no unsafe in-flight action would be disrupted. Capture pre/post device version, data/receipt continuity and service state. Do not change business permissions, posting schedules, policy notices or pending uncertainty merely to create a successful demo. Maintain a rollback procedure that preserves evidence and prevents duplicate effects.

## Completion and reporting

Update tasks.json and STATUS.md together after meaningful work. State transitions require evidence: NOT_STARTED → IN_PROGRESS → IMPLEMENTED → TESTED → DEVICE_VERIFIED → PILOT_VERIFIED → ACCEPTED. Where a stage does not apply, record a reviewer-approved rationale; do not invent a device result. BLOCKED/DEFERRED records include reason, impact, owner, next action and review date. Documentation alone closes no implementation task.

A task can be ACCEPTED only with its specification satisfied, required negative/regression checks passing, scope-specific device/pilot gates met, evidence linked and independent/owner acceptance recorded. Release/mission completion additionally requires all mandatory scope tasks and production gates; excluded features remain explicitly excluded.

Report what changed and why; exact checks and limits; artifact/source identity; install status per phone including TPS; eligible/verified/uncertain counts; unresolved risks and next action. Say UNCERTAIN for unverified claims. Never claim zero crashes/ANRs without an observation window and coverage. Never describe a pilot or learning improvement as successful before its data supports it.
