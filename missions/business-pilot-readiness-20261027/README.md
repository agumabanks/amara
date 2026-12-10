# Amara: business setup, capability delivery and measured pilot reliability

Created: 27 October 2026. Owner: Aguma Banks. Status: IN_PROGRESS; implementation and live acceptance remain open.

## Objective

Make Amara configurable at installation for different businesses using an owner-approved business profile, fast scoped memory, verified channel workflows, and repeatable pilot measurements. Deliver the marketing, inquiry handling, human handoff and relationship tasks that a business explicitly enables. Publish only claims supported by evidence for the exact business, language, channel, build and device being offered.

A business type supplies suggested questions and workflows; it never grants permission. All businesses receive the same core engine with optional capability packs. Unsupported industries or high-risk activities must be restricted or handed to a human. “Any business” means configurable basic assistance, not automatic expertise or permission in every industry.

## Read in this order

Engineering agents must first read [AGENTS.md](AGENTS.md), follow the [staged execution plan](EXECUTION_PLAN.md), and write a [concrete task specification](templates/task-spec.md) for each implementation increment. When editing application code outside this mission folder, explicitly include this instruction in the agent task; directory scope alone will not apply this file there.

1. [Baseline and existing evidence](BASELINE.md)
2. [Task backlog and dependencies](TASKS.md)
3. [Business setup and memory contract](BUSINESS_SETUP.md)
4. [Reliability measurement contract](METRICS.md)
5. [Implementation and verification matrix](VERIFICATION.md)
6. [Pilot operation and improvement loop](PILOT_PLAYBOOK.md)
7. [Data handling and evidence storage](DATA_AND_EVIDENCE.md)
8. [Current status](STATUS.md) and [machine-readable task tracker](tasks.json)

Templates: [business profile](templates/business-profile.example.json), [pilot manifest](templates/pilot-manifest.example.json), [measurement record](templates/measurement-record.example.json), [weekly review](templates/weekly-review.md), [capability certificate](templates/capability-certificate.md), [incident report](templates/incident.md).

## Rules for execution

- Inspect applicable repository instructions and current changes before editing. This workspace contains substantial pre-existing work. Preserve it and preserve receipts.
- Implement one scoped increment at a time; record files, tests, commit/source digest, artifact hash, installed version and device identity.
- Keep the existing grace-period and SideEffectRunner transaction semantics. Extend callers and admission checks without weakening approval, identity, consent, verification or replay protection.
- Do not enable unsupported channels, send customer messages, post publicly, or collect client information merely because a task is listed here. Bind execution to the pilot's explicit permissions, accounts, recipients and approved content.
- A feature is not DONE because code compiles. Require implementation, tests, device acceptance, business acceptance and linked evidence. Use UNCERTAIN when proof is missing.
- Never retry uncertain or removed content, clear policy notices, appeal, start policy training, fabricate outcomes or erase failure history to improve scores.
- The mission is documentation and an execution plan at creation. Example records are synthetic and must never appear in pilot aggregates.

## Completion condition

All required tasks for the selected pilot scope have current evidence; every deferred feature is visibly excluded from the offer; zero unresolved critical safety failures; pilot gates in METRICS.md passed for that scope; owner accepts the report. Commercial rollout additionally requires the production and security gates. Passing one pilot does not certify other businesses or platforms.

LinkedIn and destination selection: see [channel marketing and app discovery](CHANNEL_MARKETING.md), including separate organic-post and paid-ad workflows. The backlog now contains 38 tasks.

## Employee readiness and continuous operational learning

The mission now has **38 tasks**. [Employee readiness and continuous operation](EMPLOYEE_READINESS.md) defines certified jobs, complete journeys and 24-hour availability. [Learning from operations](CONTINUOUS_LEARNING.md) defines learning from mistakes, successes, owner corrections and pilot evidence, with measurable validation and safe rollback. This is a core hardening track, not a promise of perfect unrestricted phone operation or autonomous model retraining.
