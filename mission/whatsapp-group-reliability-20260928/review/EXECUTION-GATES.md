# Remaining WhatsApp closure work

This is the follow-on implementation/acceptance brief. Read REVIEW.md and VALIDATION.md first. Keep Avatar Ads and unrelated fleet edits untouched. Do not clear old effects, turn features on, or send test messages to customers. Source fixes do not close device acceptance. These tickets explicitly describe what the submitted implementation still lacks.

## C01 — One authority for all group promotions (source repaired; acceptance pending)

Objective: eliminate policy/cadence/uncertainty bypass through the legacy morning-broadcast group loop.

Files: `modules/MorningBroadcastModule.kt`, `core/AgentRuntime.kt`, `core/work/WorkExecutor.kt`, `core/work/WorkQueue.kt` only if needed; `MorningBroadcastTruthTest`, queue integration tests.

Inputs: directory ID, per-group promote flag, due/paused state, current signed shop and effect ledger. The reviewed implementation originally called `sendToWhatsAppGroup` independently using name/content-derived keys. This review removed that loop; group promotion is explicitly left to the existing periodic scheduler. A regression asserts no group receipt is created by the morning run and no group delivery is claimed. Validate that this behavior satisfies final device acceptance.

Current output: the periodic source owns due group opportunities; the morning run creates no extra group opportunity and reports that group promotions are scheduled separately. Keep status/TikTok legs independently accounted for. Do not reintroduce the independent text-send loop. If a future explicit morning group request is needed, route it through the canonical queue with the same durable occurrence identity. Queued is not delivered. Do not introduce a second caption/media path that bypasses group topic/price/media requirements.

Acceptance/tests: Groups OFF, promote OFF, held/uncertain, duplicate display names, name reuse, future due time, shop switch and missing directory cause zero group dispatch. Two simultaneous morning/periodic wakes create one logical eligible group occurrence. One group's hold leaves another eligible. Verify no text-only ad fallback. Result metadata distinguishes delegated/queued from verified delivery. Cancellation after accepted dispatch remains uncertain.

## C02 — Bind reconciliation to one original occurrence (P0)

Objective: resolve genuinely provable historical effects without wrong-receipt or old-photo success.

Files: `core/GroupEffectReconciliation.kt`, `core/AmaraMemory.kt`, `core/work/WorkExecutor.kt`, media binding store, `actions/AccessibilityActions.kt`, tests.

Inputs: exact original effect/work ID, stable directory ID, verified shop scope, target package, immutable original content/media hashes, dispatch timing, and independently observed delivery evidence. Never infer shop from group ID or write a placeholder hash.

Output: an additive durable receipt-context table or equivalent transactionally bound store; a reconciliation record references that context and an occurrence-specific proof. Its producer must prove that the observed outgoing row is the original occurrence, not another ad with the same caption. UI timestamp alone is insufficient when multiple matching sends can occur in that time interval. Unverifiable legacy records remain held with a visible reason. A new verified resolution cannot be overwritten by an unrelated insufficient observation; contradictory proofs require review. Bounded queries must include receipts that have no reconciliation record.

Acceptance/tests: two same-name groups, shop A/B switch, identical captions on different dates/attempts, mismatched media, late delivery, ACTING/VERIFICATION_PENDING orphan, wrong originalWorkKey, same-ID collision, duplicate evidence insertion, conflicting resolutions, process death between append and schedule update. Original terminal receipt remains unchanged. Only proven resolution resumes future cadence; never replays the original. No automatic clearing from owner Resume. This requires a real proof design; an unbound caption/status screenshot is not sufficient.

## C03 — Complete current-version navigation evidence (P1)

Files: `actions/WhatsAppGroupNavigation.kt`, `WhatsAppNavigationOutcome.kt`, `AccessibilityActions.kt`, `modules/WhatsAppConversationRoutes.kt`, `services/AgentNotificationListenerService.kt`, tests/fixtures.

Inputs: sanitized structural trees for OPPO WhatsApp 2.26.36.74 and TPS 2.26.37.73; package, origin directory ID, exact expected title. Preserve personal text outside repository fixtures.

Outputs: stage-specific outcomes from actual selector observations, exact-candidate counts with unknown distinct from zero, meaningful package/origin binding, route registration populated from notification context, and a wired read-only navigation path independent from composer availability. Read-only access never grants send permission. Archived/unsupported/owner-interrupted cases must be explicit; no guessed/fuzzy recipient fallback.

Acceptance/tests: zero/one/two exact candidates, group vs contact same title, full icon label plus truncated title, U+200B input, null empty editor, search transition delays, expired route, absent composer/admin-only group, package switch and owner takeover. Verify final recipient selection immediately before Send; exact name alone cannot resolve known duplicate groups. Synthetic tests must not be presented as observed-version device certification.

## C04 — Make recovery/metrics bounded and complete (P1)

Files: `WhatsAppGroupSettings.kt`, `WhatsAppGroupSource.kt`, `WorkBlockers.kt`, `AmaraMemory.kt`, `RuntimeStatusSnapshot.kt`, diagnostic export and receiver.

Inputs: persisted original receipt reference, last recovery check, current policy state and observed readiness.

Output: coalescing keyed by stable group + reason + original effect with no overlapping pending recovery after policy changes; receipt-only checks need no catalogue/network; actual counts for eligible opportunities, dispatches, verified effects, uncertainty and recovery attempts. The review replaced routine status full-ledger scans with SQL aggregation over the existing state index and keyed diagnostic lookup; preserve and benchmark this change. Distinguish owner OFF, feature OFF, Accessibility disabled/unbound/crashed, missing package/account, unsupported variant, destination permission and group hold. Unknown must remain unknown.

Tests: seven-day fake-clock simulation, frequent duplicate wakes, restart, interval edits, OFF/ON, receipt change, manual resume against uncertainty, stale queued recovery, healthy-group isolation, single initial alert plus bounded reminders and immediate substantive-state update. Schema tests enforce bounded record/byte sizes, hash/enum allowlists, unknown fields, exact work/effect joins, DUMP protection and export failure reporting. Count effects with no reconciliation record; never claim readiness merely because feature is enabled.

## C05 — Close original W1 inbound and manager workflows (P1)

Files: existing origin/reply/draft/consultation/follow-up modules and corresponding tests; modify only when a reproducible gap is found.

Inputs: all W1-01–08 scenarios in `mission/amara-fleet-network-20260923/WHATSAPP_ACCEPTANCE.md`, September 21 memory handoff, September 25 review and September 26 follow-up.

Output: evidence per scenario on the final candidate, linking input event/job/attempt/effect IDs without private message content. Include duplicate notification/reboot, long collapsed input, long multipart output, target switch during generation, crash before/after send, newer inbound superseding a pending draft, scoped follow-ups, manager ASK-reference round trip and expiry/shop switch. Preserve historic uncertain replies; never use broad replay to manufacture completion.

Acceptance: zero wrong-recipient, duplicate, cross-shop or unapproved effects. Each required case has a current-build receipt or explicit blocked reason. Source tests alone do not close the live case.

## C06 — Integrated candidate and controlled pilot (release gate)

Inputs: Avatar Ads agent's completed source, passing C01–C05 code tests, original W2-01–09 acceptance matrix, current device readiness and specifically authorized canary recipients/content.

Steps:
1. Build the unmodified integrated project. Run full Android regression, relevant Flutter checks, lint, side-effect-boundary script and diff checks. Do not deploy the temporary source-exclusion test harness.
2. Produce version, APK SHA-256 and signing certificate; preserve installed data/receipts and additive-schema downgrade behavior. Review exact changed paths. A compile failure is a release blocker.
3. For TPS, obtain owner-visible Accessibility recovery according to `/root/.codex/skills/amara-apk-device-recovery/SKILL.md`; no secure-setting writes, force-stop or uninstall. Verify bound/not crashed, notification listener, overlay, battery exemption and foreground service. OPPO wireless timeouts are unknown observations, not evidence of an app failure or readiness.
4. Run only specifically authorized WhatsApp canaries: three short replies, two long replies including interruption/restart, two scheduled group opportunities, and a failed group followed by an eligible healthy group. Cover both supported app variants/versions before claiming support. Actual device testing must preserve receipts around each crash boundary.
5. Observe 24 hours per changed build with eligible traffic, then seven days before broader rollout as required by the existing reliability mission. Report sample denominators, unique effects, latency, queue age, recovery rate and unchanged holds. Zero traffic cannot pass delivery gates.
6. Roll back the new behavior on any wrong recipient/duplicate/cross-shop effect; retain diagnostic and receipt evidence. Do not restore a stale database over newer receipts or replay uncertainty after APK rollback.

Outputs: immutable reviewed commit/diff, full-build/test logs, APK/signing identity, per-device certificate, scenario/receipt matrix, before/after observation windows, explicit remaining risks and rollback result. Only then update mission closure status.
