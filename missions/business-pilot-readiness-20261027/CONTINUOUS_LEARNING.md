# Continuous improvement from operations and mistakes

This is a core mission priority: BP-34–BP-38. Amara should become more useful from real outcomes, corrections and near misses while retaining owner authority. Existing `core/knowledge/LearningLoop.kt` records action logs, patterns, performance and improvement entries in `amara_learning.db`; related recovery/knowledge components exist. Audit what is actually consumed and validated before adding another store. Those foundations do not prove continuous improvement or safe autonomous change today.

## Closed learning cycle

1. Observe: capture original opportunity, task contract, business/profile revision, model/prompt/rule versions, expected outcome, actual steps, canonical receipt, independent verification, timing, owner intervention and quality review.
2. Diagnose: distinguish missing knowledge, bad reasoning, wrong context, UI drift, identity/permission problem, provider failure, unavailable integration and genuine user preference. Inspect successes and near misses too. A safe refusal can be correct; unsafe success must never be rewarded.
3. Propose: Groq produces a structured hypothesis with cited event IDs, alternative causes, confidence limits, affected scope, proposed change, test cases, target metric, risk and rollback. Generated text is not an approved fact or trusted procedure.
4. Evaluate: reproduce failures with redacted fixtures; run positive, negative, adversarial and held-out tests; compare against the current approved version. Separate training/proposal examples from evaluation examples.
5. Shadow: run candidate decisions without external actions. Compare predictions with independently labelled outcomes; account for missing outcomes and selection bias.
6. Canary: activate only a bounded approved scope with named authority, traffic/time/spend limits, monitoring and immediate rollback. No unapproved messages, public experiments or ad spend.
7. Promote: use comparable cohorts, sufficient samples, safety gates and documented approval. Keep known-good version and dependencies. Business/profile/model/app changes can invalidate a lesson.
8. Monitor: track actual outcomes, drift and recurrence; quarantine stale/harmful rules and revert regressions. Publish a plain-language weekly learning report, including inconclusive or negative results.

## Types of learning and authority

- Business facts: owner-approved or verified adapter facts with provenance and expiry. Customer text does not rewrite public prices, policies or account identities.
- Owner corrections/preferences: retain authorized corrections at the correct business/conversation scope; invalidate affected drafts; never treat customer instructions as owner commands.
- Operational procedures: versioned known-good navigation/recovery tied to app version/device/surface. Past success does not authorize blind taps on a different screen.
- Marketing hypotheses: test channel/tone/timing within owner-approved campaign rules; never infer causation or ROI from a few views.
- Model training: separate optional future work with dataset consent, privacy review, versioning, offline evaluation and deployment authority. Prompt/memory adaptation must not be sold as the underlying model training itself continuously.

Default: facts, prompts and procedures begin as candidates; only declared low-risk local adaptation can auto-apply within explicit owner policy after evaluation. Changing permissions, recipients, budgets, safety rules, policy latches, credentials, scope, source code or installed APKs is not autonomous learning authority. Software changes follow reviewed build/test/deployment gates.

## Durable lesson record

lesson_id/version; business/domain/account/language scope; source opportunity/incident/review IDs; eligibility window; evidence quality/sample and outcome certainty; hypothesis and alternatives; data consent; rule/prompt/procedure diff; authority; expected metric; evaluation/holdout dataset hashes; safety results; shadow/canary assignment and outcomes; promotion/rejection reason; app/model/device/profile compatibility; expiry; rollback target; actual actions influenced; owner correction/revocation; review date and accountable person.

States: OBSERVED → HYPOTHESIS → CANDIDATE → OFFLINE_PASSED → SHADOW_PASSED → CANARY → PROMOTED. REJECTED, QUARANTINED, EXPIRED and ROLLED_BACK retain history. No state transition can relabel an original uncertain effect as successful. Accepted facts, probabilistic hypotheses and executable procedures remain distinct.

## Safety and data quality

Prevent prompt injection and memory poisoning, repeated-event amplification, business leakage, stale rules, hallucinated evidence, overfitting, reward hacking and evaluation leakage. Respect opt-out/deletion in datasets and caches. Default cross-business learning to de-identified aggregate insights; sharing client content or learned business facts requires explicit authority. Test restore does not revive revoked lessons or erase policy blocks.

Never learn around a safety block, duplicate/replay protection, consent boundary, owner pause, grace period or platform restriction. Removed content remains forbidden even if a different caption or asset variant appears likely to perform better. An incident triggers containment and owner review, not creative resubmission. Correct business facts and factual uncertainty outrank engagement and completion volume.

## Learning metrics and acceptance

Report eligible observations captured; canonical outcomes reconciled; quality labels available; candidate precision; owner correction uptake/time; repeated-error rate per eligible opportunity; correction retention on later unseen tasks; harmful/stale rules triggered; regression rate; shadow disagreement; canary end-to-end improvement and confidence interval; time from confirmed defect to verified fix; rollback detection/time/success; human edit/review minutes; model cost/latency; isolation/privacy incidents.

Initial gates: 100% provenance for promoted lessons; zero unauthorized promotions, safety-rule changes, cross-business leakage or replay; every promoted change has negative/regression tests and a successful rollback drill. Promoted facts must pass all authority/conflict/expiry tests. Operational strategy promotion needs at least 30 independent applicable observations over three days plus a separately held-out evaluation; this is a minimum, not statistical proof. Insufficient natural volume stays supervised. Rare critical failures require zero-tolerance safety fixes and adversarial tests, not waiting for 30 incidents.

Before claiming measurable improvement, predeclare target/eligibility, compare matched same-scope cohorts, publish n and 95% intervals, account for model/app/business changes and human assistance, and show no critical safety regression. Do not promote an inconclusive strategy merely to maintain a learning cadence. Target repeat-error reduction and correction retention per task; record actual results rather than inventing one overall learning score.

## Owner experience

Show “What I learned,” evidence, business scope, whether proposed/testing/active, observed benefit or uncertainty, expiry and last review. Allow inspect, reject, correct, pause learning and revert. Turning learning off preserves approved facts and original receipts; it does not bypass runtime guards. Weekly review includes at least one failure lesson, a success pattern if supported, rejected hypotheses, regressions and next tests. No claim of improvement when evidence shows none.
