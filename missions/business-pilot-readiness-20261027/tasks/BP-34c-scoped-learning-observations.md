# BP-34c — Receipt-grounded learning intake and legacy adaptation quarantine

Owner engineering. Baseline920503c. Status IN_PROGRESS.
Follow mission AGENTS.md for application changes.

Problem: legacy action_log and imported patterns lack business/account/build
provenance and label DONE as verified success. They must not drive cross-business
scheduling or claim verification. Preserve these rows as historical observations.

Add an append-only observation table to existing LearningDatabase (v3 additive
migration). Intake accepts exact scoped work key/kind and a canonical receipt
supplier; missing/mismatched receipt or proof is UNKNOWN/UNCERTAIN, never success.
WorkStatus.DONE is not input to verification. Payload shop_scope is mandatory;
no fallback from current business hint to a historical job's scope.

Default-off separate learning-observation consent requires exact scope, revision
and unexpired window. No production setter/UI is introduced until consent setup
and secure retention are reviewed. Store only salted identifiers, coded states,
receipt/proof hashes, time and build.50,000-row hard stop reports CAPACITY_BLOCKED;
no deletion/pruning or source receipt mutation. Dedup exact original observation.

Integrate observationally at runtime outcome boundary with contained errors; no
change to dispatch, SideEffectRunner, grace, retries, approval or job status.
Quarantine legacy timing adaptation: scoreFactor stays neutral and no applied
learning decision is claimed until scoped evaluation/promotion exists. Existing
heuristic patterns remain inspectable and explicitly described as reported
outcomes, not verified success. No fake legacy promotion flag or model authority.

Tests: disabled intake avoids receipt read, exact scope consent, missing/mismatched
receipt, DONE cannot verify, valid receipt, blank proof, uncertain outcomes,
replay dedup, cross-business isolation, restart, privacy and bounded capacity,
v2 migration preserving history; legacy high-confidence imported timing is neutral
and does not record applied decisions. Full promotion/owner dashboard remains
BP-35–38. Rollback schema remains additive; never delete retained observations or
resurrect unscoped executable timing. No device/pilot/learning benefit claimed.
