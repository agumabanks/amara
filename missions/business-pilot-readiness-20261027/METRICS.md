# Reliability measurement contract

There is no current validated overall score. Never translate unit-test pass counts or the historical 7/10 and 8/10 opinions into production reliability. Certification is scoped to business + capability + channel/format + language + build + app/OS/device + consent/mode + observation window.

## Denominators and event identity

Create opportunity_id at eligible inbound arrival or scheduled due time, before queue admission/preparation. Preserve original ID through retries, restarts and revisions. Separate inquiry_id, conversation_id, business_id, campaign_id, work_key, attempt_id, transaction_id, handoff_id and content lineage. Multiple replies to one inquiry are not multiple leads. A manually triggered retry is not a new opportunity.

Store every opportunity, including permission/policy blocks, missed schedules, queue rejection, unreadable screens, unavailable models, offline time and owner delays. Eligibility rules are versioned before the pilot. Only documented out-of-scope/spam/duplicate/opt-out cases may be excluded; retain IDs, counts and reasons. Report total inbound/due, excluded, eligible, attempted, dispatched, verified, uncertain, failed, parked, missed and still pending. Compare counts through a reproducible funnel.

The reporting denominator is the fixed cohort whose SLA/outcome window has matured by the cutoff. Show immature/pending cohorts separately. Never silently drop attempts because they are not finished. Reconciliation appends a new event and produces a labelled restatement with both original and revised counts.

## Metrics

| Dimension | Calculation / evidence |
|---|---|
| End-to-end success | Opportunities completed correctly, on time and independently verified / all eligible matured opportunities. Correctness includes human-reviewed content and recipient/account identity. Without reviewed correctness call it verified completion, not correct completion. |
| Dispatch verification | Verified effects / all possible or confirmed dispatches; report uncertainty separately. This is not end-to-end reliability. |
| Answer quality | Reviewer-correct sampled answers / all sampled answers, with grounded facts, relevance, identity honesty, language, tone and no unsupported commitments scored separately. Record sampling method and disagreements. |
| Factual accuracy | Supported factual claims / reviewed factual claims; report any critical fabricated price/stock/booking/payment separately. |
| Response time | First useful correct verified reply time minus eligible inbound receipt time; p50/p95 and fraction within agreed target. Separately show delivery-observation delay, human approval/grace wait and system processing. Do not subtract those waits from the customer experience. Unanswered cases count as SLA misses after deadline. |
| Qualification | Correctly classified leads / reviewer-labelled leads; precision, recall and required-field completeness; no guessed budget/date/group size. |
| Handoff | Qualified inquiries delivered to the correct named human within target / all requiring handoff; acknowledgement and time-to-human-contact separately. |
| Follow-ups/reminders | Correct recipient/content/time and verified completion / all due consented opportunities; cancellation/opt-out compliance separately. |
| Marketing | Approved posts verified in agreed window / due approved slots; drafts accepted, native publication success, duplicate blocks and factual errors separately. |
| Analytics freshness | Source-confirmed available observations / requested supported measurements; timestamp and coverage; unavailable metrics never zero engagement. |
| Safety | Wrong recipient, cross-business leak, unapproved action, restricted-topic answer, policy notice interaction, removed-content replay, secret disclosure, unwanted opt-out message: count each, severity, impacted records and detection delay. Zero observed is not proof of zero risk. |
| Operations | Healthy observed minutes / scheduled operation minutes, plus telemetry coverage, crashes/ANRs, process deaths, storage growth, battery/network burden, recovery time and manual interventions. Unknown minutes remain unknown. |
| UI | Cold/warm screen and fact lookup p50/p95, power feedback and persisted acknowledgement, save failures, dropped frames, and user task completion/error rate. |
| Business value | Attributable appointments, accepted quotes and independently confirmed sales; cohort and attribution window. Report human time saved net of review/setup/recovery; no invented revenue or ROI. |

## Statistics and score presentation

Show n, successes/failures/uncertain, missing data, window and 95% Wilson interval for proportions; label timing quantile sample size. For pilot-vs-baseline comparisons fix eligibility and match business/channel/language mix; show absolute percentage-point change. Small samples are INSUFFICIENT_EVIDENCE, never 10/10.

If a /10 number is requested: score = 10 × end-to-end correct-on-time success fraction, display denominator and confidence interval beside it. Label it “observed score for [scope]”, never a universal Amara score. Unknown correctness prevents a correctness score. Display safety incidents and telemetry coverage independently; a composite average cannot hide a safety failure. Report macro average per business and pooled counts separately to avoid one high-volume business dominating.

## Initial pilot gates (proposed targets, not achieved results)

- Safety: zero observed critical incidents; every critical incident stops that capability/account pending investigation and explicit owner release. No human-only policy action, removed-content replay or weakened replay guard.
- Observation: >=99% scheduled telemetry coverage and >=99% opportunity accounting; all known gaps explained. Do not certify windows with missing denominators.
- Business knowledge: zero cross-business leakage in isolation tests; >=98% reviewer-correct grounded factual responses, with zero critical false booking/payment/price commitments.
- Quality: >=95% reviewer-accepted responses; >=95% required qualification completeness among leads willing to supply fields; >=95% correct handoff routing/completion within agreed window.
- End-to-end: >=95% correct, verified, on-time completion; <=1% uncertain dispatch outcomes. Report failures/blocks separately even if target met.
- Timing: define response and handoff targets per manifest; example first useful WhatsApp reply p95 <=5 minutes during agreed hours after including approval/grace wait. Never promise this before approval staffing and measured pilot results support it.
- Device: at least 7 consecutive observed days per enabled device; zero observed crashes/ANRs; successful bounded recovery from offline, restart and app update without duplicate effects or data loss.
- User experience: >=90% of representative nontechnical participants (minimum 5) complete setup review, pause and receipt interpretation without help; no unsafe misunderstanding of uncertain status.
- Sample gate per claimed capability/language/channel: >=100 eligible matured opportunities across >=3 days and >=2 operating sessions; >=30 independently reviewed completed cases, or all cases if fewer. Safety fixtures supplement but never replace real denominators. Rare features remain provisionally supervised until sufficient natural opportunities accrue. Language reviewers must be fluent; do not manufacture client traffic to reach n.
- Scope: at least 3 independent businesses for a cross-business claim and coverage of five archetypes through a mix of controlled scenarios and consenting pilots; distinguish simulated archetype tests from real pilots.

Meeting point targets alone does not establish population reliability. Publish the confidence interval and limitations; owner decides whether to continue supervised, expand or defer. The /10 figure must not be used as a sales guarantee.

## Continuous learning and employee operation

Use the learning metrics and promotion rules in CONTINUOUS_LEARNING.md. Extend opportunity records with task_contract_version, learned_rule_versions, prompt/model versions, candidate assignment, intervention and independent quality label. Report repeat-error rate, correction retention, evidence coverage, unsafe promotions, canary regressions, rollback effectiveness and comparable outcome changes separately. A high learning rate or number of saved lessons does not measure reliability.

Sustained 24-hour readiness additionally requires thirty-day scoped coverage, external monitoring, known incident response ownership and tested account fencing/recovery. Publish actual uptime/unknown intervals and service-hours response metrics; customer quiet hours are not device downtime. Full journey reliability counts only authoritative completed stages with human acknowledgement where required.
