# Supervisor’s field review

Use this sheet after a completed release. No phone operation or deployment is requested by this document. The rates and sample sizes are mission proposals. Existing consent, eligibility, caps, owner stops and signed shop checks remain binding.

## Practical sequence

1. Lead records the build, business scope, device and app versions, enrollment, expected schedule, intended channel enablement and last-known-good comparison. Use opaque identifiers. Do not copy customer data into the ticket tracker.
2. At two hours, compare both installs separately with retained settings and the correct approved artifact. Check active work and heartbeat independently. Record duration and reason for every gap. A working TikTok channel cannot clear a WhatsApp failure.
3. At 24 hours, review charge and network across idle periods, post-resume activity and duplicate suppression. Check receipt age before evidence expires. Never wait for the end of the week to inspect a time-limited receipt.
4. At 48 hours, repeat the original receipt audit and reconcile stage counts with the new opportunity records. Measure preparation failures even when no delivery started. Compare against similar eligible hours, configuration and app versions. The original 219 are actions, so the baseline opportunity rate is unknown.
5. At seven days, decide per scope. Extend observation without accelerating schedules when the sample is short. Retest any changed version or affected scope. Review again weekly and after any app, package, permission, screen layout, shop, network or signing change relevant to a previous defect.

## Using scorecard.csv

Keep an original blank copy. Each row represents one device and one channel over one observation window. Split by shop, account and destination where relevant. Duplicate a row for each approved assignment and checkpoint. Keep the two phones separate. Use full-precision rates for decisions. Empty means unknown. Enter zero only for an observed zero.

- Due = eligible + excluded by policy at due time + unknown eligibility. Exclusions need a contemporaneous reason. Unknown or unreconstructed due counts prevent a pass. Explain declines in due or eligible volume before comparing rates.
- Eligible = verified + unresolved + failed before dispatch + other confirmed failure + missed + still open. Count one final state per original opportunity at cutoff. After a possible dispatch classify a missing result as unresolved, even if the worker crashed. Never classify it as a safe pre-send failure. Accepted sends and diagnostic attempts are separate counters and can overlap other columns.
- Report verified / eligible, unresolved / accepted sends where the numerator is linked to an accepted Send, and age of the oldest unresolved action. Report possible dispatches without a recorded tap separately. A zero denominator is unknown. A due slot that expires during technical downtime stays visible.
- Use at least 100 eligible slots and 99% verified for feed, group chat advertising, Instagram and eligible Shorts. Use at least 50 and 98% for Stories, Group Status and My Status. Apply per enabled device and channel with destination exceptions visible. A consistently failing destination cannot be hidden in an aggregate. Never lower safeguards or generate extra opportunities to meet a target.
- For public comments, separate discovery, relevance and eligibility from actual comments. Proposed pilot criterion is 20 naturally eligible opportunities with manual review of each, at least 19 verified, zero unsafe or irrelevant actions and every disputed action investigated. An intentional no-comment decision is recorded separately. Customer replies and order approvals have no live volume target in this mission.

## Evidence required beyond delivery rates

| Risk | Proposed test and field evidence |
| --- | --- |
| Access and safety | Every synthetic logout, wrong account, wrong shop and unauthorized audience case stops before an external action. Require one local incident per episode and zero repeated registrations, cross-package substitutions or forced resumes. Check owner-confirmed relink separately. |
| Power and service health | Simulate missing acknowledgements for three expected heartbeat intervals and an owner pause. Require distinct states, a single incident when observable and no automatic restart of paused work. On both devices explain every gap of 15 minutes or more in expected five-minute heartbeats. Any unobserved gap is unresolved. |
| Media | Require zero attempts to render a known unchanged missing slot during a valid hold. Count new 404s by stage, final template and asset. Track distinct affected slots and the ratio to eligible slots even when a fallback succeeds. Investigate every repeated fingerprint. |
| Inbox | Run fixtures for repeated notices, multiple messages under one notification key, unreadable summaries, owner commands and stale messages. Require zero false customers in the fixture, retention of each genuinely new message and zero sends while paused. Check backlog age and owner alerts separately. |
| Performance | Compare at least two matched 30-minute idle and two active samples per device against the last sound build under equivalent workload and power. Record CPU, charge, cold-start delay, health-check duration, log bytes and missed slots. Investigate a repeatable increase above 20% or any new deadline miss. If comparisons are unavailable, mark the performance verdict unproven. |
| Evidence integrity | Check all disputed results and a random sample of at least ten new verified results per active device and channel, or all if fewer. Use existing permitted evidence and a second reviewer. Check original timestamps, target, media and account. A disagreement suspends the claim until resolved. Never ask an audience member for confirmation without authorization. |

## Decisions and recurrence

- **Stop** on any wrong recipient, duplicate, unauthorized action, false confirmation, evidence loss or consent bypass. Preserve the original transaction and escalate to the lead immediately. Halt further rollout. Use existing authorized controls, without wiping, downgrading or sending again.
- **Regressed** means a known failure pattern returned or a measured target failed with sufficient evidence. Reopen its ticket. Record phone, app version, original slot, last good version, first bad version and a new failing regression fixture. Rerun both profiles after the fix.
- **Blocked** means a named external dependency or owner decision prevents progress. Record the responsible party and next check. Keep excluded channels visible. A correctly enforced hold can pass a safety test while availability stays blocked.
- **Insufficient evidence** means missing denominators, weak proof or too few eligible opportunities. Continue passive observation within existing permissions. Never roll the observation window forward solely to discard a failure.
- **Proven for this scope** requires all applicable safety, sample, coverage, quality and field checks, with evidence links and an independent reviewer. Historical unknowns remain historical. Any waiver must stay visible and cannot waive consent or safety.

Report per phone what changed, what verified, what remains held, what the owner must decide and which ticket reopens next. The lead signs the release decision. A reviewer signs the separate reliability decision.
