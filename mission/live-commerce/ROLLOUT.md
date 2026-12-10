# Rollout and rollback

Default feature flag OFF. A normal upgrade preserves cadence, shop bindings and all posting behavior. No public LIVE or production infrastructure change is authorized merely by this plan. The coding agent finishes reviewable local code/private tests before requesting any still-required deployment/public-test authorization.

## Gates and stages

| Stage | Entry / work | Exit |
|---|---|---|
|0 — private engineering | LC-00–23 applicable tickets, buildable mock/local test environment; platform adapter can't go public in tests | deterministic tests, existing regressions, security/cross-tenant tests, no direct platform clients; unresolved gates clearly reported |
|1 — device qualification | LC-01/02/24/25 on target Android9–12 and3/4 GB cohorts; explicitly authorized stream tests only | actual input/audio/comments/privacy/zero-touch capability, licensed voice/language,6 h soak, SLA/memory/network report |
|2 — one node | seller consent, certified build/account, finite scheduled window, support contact, enrolled catalogue/avatar, remote stop tested | three successful3 h sessions followed by one6 h session; post cadence resumes; no safety/privacy incident |
|3 — three nodes | stage2 stable; capacity reserved, distinct network/OEM coverage | seven days across all3, ≥95% starts within60 s of schedule, no duplicates/wrong-shop actions, original media/interaction gates maintained |
|4 — ten nodes | representative sellers/languages/OEMs, no unsupported profiles slipped in |14 days, ≥98% successful eligible sessions, all incidents reconciled, accepted cost/live-hour, six-hour evidence on each supported profile |
|5 — wider network | owner acceptance of pilot evidence and capacity/cost; minimum20% reserved headroom | staged percentage expansion with same per-device/account gating; no claim100k simultaneous without load/capacity evidence |

Any wrong-shop effect, biometric leak, unintended physical mic capture, private-screen leak, duplicate LIVE start, unreconciled LIVE or known false deal stops rollout immediately. Two critical crashes on one build, >5% session failures over24 h, PSS cap breaches or SLA failure freeze expansion and disable starts on affected profiles. Kill switch prevents new starts/comments and asks active device to stop; server cannot force-close TikTok. UI stop failure triggers NEEDS_OWNER, retains reservation and alerts; don't mark ended by flag alone.

## Rollback order

1. Disable new live admissions globally and locally with revisioned flags. Preserve existing posting settings.
2. Request graceful verified stop of active sessions; reconcile unknown sessions on device. Preserve critical stop/control pathways while starts are disabled.
3. Cancel pending inference/jobs, revoke grants, drain uploads/events; remove future live occurrences and reservations only after confirmed end or safe pre-start cancellation.
4. Roll back to an APK that already understands unknown WorkKind/schema values. If older target cannot, drain new-kind queue entries first and verify. No destructive downgrade migration or uninstall.
5. Keep additive backend schemas and telemetry until reconciliation; roll back service image/config independently. Restore only versioned config, never overwrite current owner controls with old backup JSON.
6. Run ordinary posting/draft regression and confirm original cadence. Retain incident evidence under redaction/retention policy.

Pilot report: node hashes, build/account certificates, language/model versions, schedule and effective timezone, measured budgets/costs, starts/stops/uncertainty, outages/gaps, comment response distribution/coverage, viewer metrics provenance, verified vs estimated GMV, owner friction count, issue owner and remediation. User-visible controls remain toggle, schedule, status, stop and privacy/delete; avoid exposing internal queue/model complexity.
