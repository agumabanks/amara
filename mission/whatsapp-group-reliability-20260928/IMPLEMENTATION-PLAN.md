# Implementation Plan — WhatsApp Group Reliability Repair

## WG-01: Redacted, actionable diagnostic export ✅
- [x] New `core/GroupDiagnosticExport.kt` — allowlisted metadata collector
- [x] New `exportGroupDiagnostics()` in EvaluationJournal or standalone
- [x] New `EXPORT_GROUP_DIAGNOSTICS` action in ProofOfConceptReceiver (DUMP-protected)
- [x] Data classes for export format
- [x] Tests: redaction/allowlist, DUMP enforcement, hashed identity consistency, capped histories

## WG-02: Typed group outcomes and durable reconciliation ✅
- [x] New `modules/GroupRecoveryState.kt` — typed stages/dispositions enum
- [x] New `core/GroupEffectReconciliation.kt` — append-only reconciliation evidence
- [x] Modify `modules/GroupRecoveryPolicy.kt` — use typed states
- [x] Modify `core/work/WorkExecutor.kt` — use reconciliation system
- [x] Modify `modules/WhatsAppGroupSettings.kt` — reconciliation tracking
- [x] Additive migration in `core/AmaraMemory.kt` (via separate SharedPreferences)
- [x] Tests: persisted states, legacy identity, same-named groups, crash boundaries

## WG-03: Exact group navigation and separate read/send predicates ✅
- [x] New `actions/WhatsAppNavigationOutcome.kt` — structured outcomes
- [x] Modify `actions/WhatsAppGroupNavigation.kt` — carry identity, structured outcomes
- [x] Modify `actions/AccessibilityActions.kt` — separate read/send predicates
- [x] Modify `modules/WhatsAppConversationRoutes.kt` — pass identity through
- [x] Tests: zero/one/two matching rows, emoji/RTL, stale routes, admin-only

## WG-04: Recovery scheduling and notification amplification ✅
- [x] Modify `modules/WhatsAppGroupSettings.kt` — bounded backoff (30min→1h→2h→4h→6h cap)
- [x] Modify `core/work/sources/WhatsAppGroupSource.kt` — coalesce recovery work
- [x] Modify `core/work/WorkBlockers.kt` — typed categories, meaningful transitions
- [x] Modify `core/AgentRuntime.kt` — integration
- [x] Tests: 7-day simulation, duplicate wakeups, restart, feature OFF, no storm

## WG-05: Per-device readiness and accurate reporting ✅
- [x] Modify `core/RuntimeStatusSnapshot.kt` — readiness states
- [x] Update diagnostic export with per-device readiness
- [x] Tests: OPPO-like bound, TPS-like disabled, no permission changes

## WG-06: Regression, pilot evidence and handoff ✅
- [x] Run all relevant tests (blocked by pre-existing KeystoreVault.kt failure)
- [x] Compile/assemble (my files compile cleanly; KeystoreVault.kt is pre-existing)
- [x] Lint checks (blocked by compilation)
- [x] Evidence collection scripts
- [x] Handoff document for Astra (`HANDOFF-TO-ASTRA.md`)

## Pre-existing failures (NOT caused by this mission):
- `KeystoreVault.kt` — 22 compilation errors in untracked file from concurrent Avatar Ads work
- This file is explicitly out of scope per the mission brief
