# EXECUTE: WhatsApp group reliability repair — isolated from Avatar Ads

The owner requests a code fix for costly WhatsApp group blockers on both Amara phones. Read `mission/whatsapp-group-reliability-20260928/FINDINGS.md` and `summary.json` before changes. This mission is independent of the concurrently implemented Avatar Ads feature. Do not edit its new modules, backend APIs or enrollment flow. Coordinate changes in shared WorkExecutor/AccessibilityActions/AgentRuntime files; preserve all existing uncommitted work and never reset/clean the workspace. Use narrow patches or an isolated worktree once ownership is understood. Do not overwrite the other agent's implementation.

Goal: increase correctly verified group delivery and safely resolve stale holds, without duplicate sends, wrong-group sends, permission expansion or misleading success metrics. Do not “fix” this by clearing blockers, marking receipts verified without evidence, retrying UNCERTAIN sends, fuzzy-matching recipients or turning disabled features ON.

## Evidence already collected

Latest-build OPPO:530 WA_BROADCAST SKIPPED outcomes (371 unresolved old-send holds,100 exact search-result failures,53 search-surface failures,6 foreground failures);2 VERIFIED group effect receipts;1 generic morning-broadcast composition failure. TPS:1 autopilot-OFF skip, no group effects in that segment, Accessibility disabled/unbound at inspection. WhatsApp versions differ: OPPO2.26.36.74, TPS2.26.37.73; TPS also has Business installed. Treat counts as work outcomes, not message failure rates. Older receipts may be outside retained logs. No private database extraction was possible on release APKs.

## WG-01 — Add redacted, actionable diagnostic export

Files: `core/EvaluationJournal.kt`, `receivers/ProofOfConceptReceiver.kt`, `core/AgentRuntime.kt`, `modules/WhatsAppGroupSettings.kt`, `core/AmaraMemory.kt` (narrow read-only query only), tests and this mission's evidence scripts.

Implement a DUMP-protected diagnostic export alongside existing EXPORT_OBSERVATION with allowlisted metadata: hashed stable group ID/shop scope, target package/version, enabled/listen/reply/promote/paused flags, stable reason code, lastAttempt/lastSuccess/nextDue/nextRecovery, original work/effect hashed IDs, persisted state, dispatch timestamps/proven-dispatch status, reconciliation IDs/status, candidate-count/selector-stage, owner/Accessibility readiness. Do not export names, group text, captions, images, credentials, URLs or raw UI trees. Do not serialize entire ledger rows. No wake/send/toggle or receipt mutation from export. Keep bounded size and async IO.

Tests: redaction/allowlist, DUMP enforcement, unavailable DB/readiness, hashed identity consistency, capped histories. Acceptance: can distinguish historical uncertain receipts, never-dispatched failures and intentionally disabled groups on each device; no claim old receipt delivery is known until correlated evidence exists.

## WG-02 — Typed group outcomes and durable reconciliation

Files: `modules/GroupRecoveryPolicy.kt`, new `modules/GroupRecoveryState.kt`, new `core/GroupEffectReconciliation.kt`, narrowly scoped additive migration in `core/AmaraMemory.kt` or a dedicated DB, `core/work/WorkExecutor.kt`, `modules/WhatsAppGroupSettings.kt`, tests.

Replace error-string control decisions with typed stages/dispositions: PRE_SEND_TRANSIENT, DESTINATION_NOT_FOUND, DESTINATION_AMBIGUOUS, POSTING_RESTRICTED, PERMISSION_OFF, DEVICE_NOT_READY, DISPATCH_UNCERTAIN, VERIFY_PENDING, VERIFIED, RECONCILIATION_UNRESOLVED. Human wording is presentation only. Scope unresolved queries by stable group identity, shop, target package and original effect ID; unknown legacy identity remains held rather than guessed by name.

Maintain original immutable/terminal side-effect evidence. Add append-only reconciliation evidence referring to the original transaction; use effective resolution consistently in recovery admission, group state and blocker display. Do not make generic UNCERTAIN automatically retryable or mutate it into NOT_STARTED. Read verification can resolve a proven original delivery and resume future cadence without sending that original again. Still unresolved means no resend. Recovery must consider stored dispatch state rather than only reason.contains("Uncertain"). Preserve transaction dedupe even when a new reconciliation proof is attached.

Bind verification to expected group/package, original occurrence/time, caption hash and available media/message evidence. Identical older captions cannot prove a newer uncertain attempt. If UI lacks sufficient discriminator, record insufficient evidence and retain hold. Do not invent WhatsApp IDs from Accessibility. Atomic persistence/order must survive crashes between evidence write, group state update and schedule resumption. Do not create an immediate catch-up burst on resolution: next occurrence follows configured cadence and proven last delivery time.

Tests: all persisted states, legacy unknown identity, same-named groups/different shops, text-wording changes, read proof vs no proof, old identical photo, crash at every commit boundary, repeat reconciliation, two overlapping recoveries, exactly zero sends during read-only recovery. Acceptance: previously resolved original effect no longer poisons future checks, unresolved effects remain held, no duplicate publication.

## WG-03 — Exact group navigation and separate read/send predicates

Files: `actions/WhatsAppGroupNavigation.kt`, `WhatsAppTargetMatching.kt`, `WhatsAppPickerSearch.kt`, `AccessibilityActions.kt` (targeted extraction preferred), `modules/WhatsAppConversationRoutes.kt`, selector fixture tests under `app/src/test/kotlin/co/sanaa/agent/actions/`.

Pass group ID/package/expected identity through open and verification; don't downgrade group history verification to generic contact search. Keep locator distinct from proof. Split readable exact-conversation verification from writable/send-authorized composer checks, so read-only/admin-restricted groups can be inspected without implying posting permission. Require fresh directory/owner permission and exact target immediately before Send. Carry recipient-selection proof into photo preview/send; never relax exact-match guards.

Replace Boolean-only navigation diagnostics with structured outcomes: no result, multiple exact candidates, missing search control, stale text readback, unsupported layout, no foreground, posting restricted. Reacquire nodes after UI changes. Bound retries/time and abandon on owner interruption. Use actual build/locale fixtures, not arbitrary sleeps or hardcoded screen coordinates. Full-name/accessibility icon fallback may locate a row; final exact identity still required. Prefix searches are locators only. Do not auto-merge duplicate group identities or transfer permission on rename. Do not switch between consumer WhatsApp and Business implicitly.

Tests: zero/one/two matching rows; repeated labels within same row; emoji/RTL/Unicode whitespace; truncated name; group-vs-contact same title; stale notification route; archived group/history; absent composer/admin-only; search transitions; owner app takeover; both observed WhatsApp versions. If real sanitized structural fixtures are unavailable, add synthetic tests but label real-build certification pending. No test sends to real groups without explicit authorization.

## WG-04 — Recovery scheduling and notification amplification

Files: `modules/WhatsAppGroupSettings.kt`, `core/work/sources/WhatsAppGroupSource.kt`, `core/work/WorkBlockers.kt`, `core/AgentRuntime.kt`; group settings Flutter screen only for truthful status presentation if needed.

Separate promotion attempts from read-only recovery checks in metrics and persisted scheduling semantics. Coalesce at most one pending recovery per stable group/reason/original effect. Use bounded backoff (initial30 min, then1/2/4 h, cap6 h) and reset only on meaningful evidence/owner-directed check. Unchanged historical uncertainty should not repeatedly consume expensive Terminal/catalogue/navigation work when no new evidence exists. Do not require catalogue/network for merely checking old delivery if no new commercial action is taken; still require fresh shop authority before new promotions. Preserve healthy groups' schedules and global owner controls.

Use typed categories for alert throttling; one initial actionable alert and updates when evidence/status changes, reminder cap6 h for unchanged unresolved holds. Keep active blocker visible with last checked/next check/what is needed. “Found group” is not “delivered photo.” Resolving one group never clears another's hold. Skipped/not-due/feature-OFF do not increment delivery-failure streaks or advance lastSuccess. Existing cold-start/upgrade recovery should not reset due times or issue catch-up blasts.

Tests:7-day fake-clock simulation of held groups, duplicate scheduler wakeups, restart, owner changes interval, feature OFF, resolution, stale queued item, healthy-group isolation and no notification storm. Acceptance: repeated unchanged recovery is coalesced/backed off, not falsely reported as send failures; normal authorized sends remain eligible.

## WG-05 — Per-device readiness and accurate reporting

Files: metadata export/readiness ports, `core/RuntimeStatusSnapshot.kt`/status presenter only where justified, mission evidence collector/report; no Avatar Ads files.

Separate service OFF/unbound/crashed, owner-disabled WhatsApp, missing app/account, permission revoked, unsupported package and individual group hold. Don't silently turn on autopilot or edit protected Accessibility settings. For actual device recovery read `/root/.codex/skills/amara-apk-device-recovery/SKILL.md`: no OPPO force-stop/uninstall, no protected settings/AppOps writes. Owner-visible restore requires appropriate authorization. Stop phone-control testing while unbound. Keep log collection available independently.

Metrics: counts of eligible opportunities, preparations, actual dispatches, verified sends, uncertain sends, recoveries/resolutions, skips by category, distinct group hashes and unresolved age. Report denominators and observation/build windows. No zero-traffic success percentage. No group claim from generic WA_BROADCAST morning failures. Exact privacy-safe work/effect joins are required; DONE can be a no-op for other work types.

Tests: OPPO-like bound device and TPS-like disabled service/feature independently; no permission changes; failed export vs absence of traffic; current-build vs historical counts. Acceptance: both-device report identifies separate readiness and reliability causes with no fabricated totals.

## WG-06 — Regression, pilot evidence and handoff to Astra

Run fresh relevant JVM/Robolectric tests, compile/assemble, appropriate lint checks, existing side-effect-boundary and evidence-redaction scripts. Cover existing `GroupRecoveryPolicyTest`, `WhatsAppGroupSettingsTest`, `GroupBreakerIsolationTest`, `WhatsAppGroupNavigationTest`, `WhatsAppPickerSearchTest`, `WhatsAppTargetMatchingTest`, inbound identity and durable side-effect tests. Record pre-existing unrelated failures; don't conceal them or expand into Avatar Ads cleanup.

Before deployment supply reviewable diff, additive migration/backfill design, downgrade safety, package checksum, tests/results and exact affected paths. Deployment or real group messages are not authorized by this coding brief alone. Prefer private fixtures and read-only authorized reconciliation first; any canary send must identify a specifically authorized destination/content. Never use production groups to discover whether a retry duplicates an old send.

After approved pilot, export matching before/after build windows. Require zero wrong-recipient or duplicate sends, durable unresolved holds where evidence is absent, bounded recovery/alert rates, and fresh evidence that resolvable groups recover. Do not claim a success-rate improvement from disabling groups or counting skips differently; separately report actual verified deliveries and activity. Preserve privacy in evidence.

Deliver to Astra for review:

1. Commit/diff and list of shared files touched; concurrent-agent coordination record.
2. Root cause → code change → regression test → real evidence table.
3. Fresh test/build commands and output summaries, including unresolved failures.
4. Redacted per-device diagnostics and exact denominators/build windows.
5. Migration, rollback and known limitations; no claim all old holds resolved without receipt proof.
6. Explicit invariants: no resend of uncertain original, exact identity, fresh authorization before new effect, immutable media/effect evidence, healthy groups unaffected.

Astra's review must inspect atomic reconciliation, target binding, cancellation/send boundaries, legacy migration and actual effect metrics—not merely passing selector tests. Do not merge/deploy just because a local test suite is green if those invariants lack evidence.
