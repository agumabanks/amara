# WhatsApp implementation review — 28 September 2026

**Decision: do not certify the WhatsApp mission complete or ship this candidate to the first clients yet.** The submitting agent's handoff overstated completion. This review repairs specific source defects, preserves historical uncertain effects, and separates those repairs from device delivery evidence. Avatar Ads and its KeystoreVault remain untouched at the owner's explicit instruction. No APK was installed, settings changed, or WhatsApp test message sent by this review.

## Scope and evidence

Reviewed the working tree on base commit `60636b4`, including the uncommitted WhatsApp implementation. The full working tree also contains unrelated fleet and Avatar Ads work. Do not reset it. The review is not a review of an immutable agent commit.

[Mission index](MISSION-INDEX.md) and [hashed inventory](mission-inventory.json) cover 129 repository mission Markdown documents mentioning WhatsApp or its group/reply acceptance tracks, including evidence subdirectories. This inventories repository history; it cannot establish that unseen conversations or external missions were reviewed. Detailed closure assessment follows below. Historical tests, installed builds, and current source are separate evidence classes.

The preceding [diagnostic findings](../FINDINGS.md) and [verified export summary](../summary.json) remain the observed workload baseline. Latest-build OPPO had 530 group-broadcast skips, two verified group-effect receipts, one generic morning-broadcast failure, and two DONE outcomes. Of the skips, 371 were unresolved prior-send holds, 100 exact-search-result failures, 53 search-surface failures, and six foreground failures. These are outcomes, not a message failure rate. TPS had a feature-off skip and no group effects in that build segment. Do not count no traffic as successful delivery.

Fresh read-only device facts are in [device-readiness.json](device-readiness.json). OPPO was on Amara 0.10.77/90 and WhatsApp 2.26.36.74, with bound/non-crashed Accessibility and overlay allowed. TPS Accessibility was disabled/unbound. The later batched OPPO diagnostic collection timed out; its latest state is unknown. Earlier direct observations are separately labeled in the JSON. An installed WhatsApp package or connected ADB does not establish account, group membership, posting permission, or successful delivery. Raw diagnostics stay outside the repository in a private evidence directory.

## Findings and corrections

| ID | Severity | Finding in submitted implementation | Review disposition |
|---|---|---|---|
| R01 | Critical | Recovery picked the first uncertain receipt by display name, but read the payload for a different lastWorkKey. It recorded `hash("shop_scope_hash")` as the shop and could treat an old same-caption photo as proof. | Unsafe automatic reconciliation removed. No historical receipt is marked delivered. Attempt-bound reconciliation remains an explicit open gate. |
| R02 | Critical | A manually resumed/unpaused group could bypass the uncertain-effect check. | The possible-dispatch guard now runs regardless of pause state; it restores a hold without replacing original work/dispatch evidence. Legacy name matches remain conservative holds. |
| R03 | High | A human-readable reason enum such as DEVICE_NOT_READY was treated as proof that dispatch never started. | Recovery now uses durable dispatch evidence through a separate typed DispatchEvidence enum. Unknown, acting, verification-pending and uncertain states never authorize retry. |
| R04 | High | New recovery-source callbacks were never supplied by AgentRuntime. Due timestamps were divided into intervals, colliding distinct scheduled occurrences. | Paused-state callback wired; paused jobs explicitly read-only; exact persisted due time preserved in dedupe keys. |
| R05 | High | A queued read-only recovery could become a normal send after a settings change. | Executor explicitly retires recovery/read-only items before entering the promotion path. |
| R06 | High | “Append-only” reconciliation overwrote an existing ID; separate store instances had separate locks. | Shared append lock, identical-record idempotence, conflicting-record rejection. This does not certify the unused proof-resolution subsystem as complete. |
| R07 | High | Diagnostic export hardcoded Accessibility READY, fabricated shop scope and seven-day coverage, reported lastCheck as lastAttempt and zero candidate count as if observed. | Readiness is observed or UNKNOWN; real package version; actual lastAttempt; unknown shop/candidates are null; snapshot times replace invented coverage; exact lastWorkKey receipt lookup. Runtime counts are populated rather than defaulting to zero. Indexed-state SQL aggregation and keyed receipt lookup avoid materializing the entire ledger for status/export. |
| R08 | Medium | Negative text containing “verified” could classify as VERIFIED. Missing/ambiguous destination no longer held on first failure. | Exact explicit VERIFIED classification only; immediate destination holds restored. |
| R09 | Medium | Backoff tests checked literal lists rather than persistence, progression or behavior. Success did not reset backoff. | Persisted clock-driven backoff/reload/cap/reset tests and success reset added. |
| R10 | High | Permission could change while the photo picker or caption preview was open. | Group send callback rechecks current permission at the final Send paths; foreground checked before label-based dispatch. Device takeover/selection-race acceptance remains required. |
| R11 | Medium | Structured navigation broke existing Boolean callers; new route identity metadata could be absent yet appear bound. | Compatibility overload restored; route creator/package checked; identity-specific open requires matching stored identity, unknown identity hash returns null. |
| R12 | Medium | Diagnostic MAX_GROUPS constant was not enforced by the exporter. | Export capped to 500 records with total/truncation fields and actual cap regression test. |
| R13 | Medium | Alert throttling ignored category/owner-action changes. Submitted tests invoked a nonexistent static classifier and included a non-test of the six-hour interval. | Classifier callable contract repaired; meaningful status changes alert immediately; persisted six-hour throttling/reload test added. |
| R15 | High | Legacy MorningBroadcastModule has a separate name-keyed group text-send loop outside group settings/cadence recovery. | Independent group text-send loop removed. Morning metadata states groups are scheduled separately; the existing per-group scheduler remains the sole delivery path. Integration regression added; live validation pending. |
| R14 | High | Agent said tests were blocked only by Avatar Ads, but WhatsApp test sources also did not compile. | Fixed navigation API compatibility, wrong shouldHold owner, diagnostic constructor, and blocker classifier test failures. Final results are recorded in VALIDATION.md, not inferred from a partial compiler run. |

The legacy display-name receipt fence is deliberately conservative: renamed/reused groups and changed shops cannot be conclusively reconciled from that field. It may retain a hold that better evidence could clear. This is not a completed solution for every historical hold.

## Validation result

The corrected native candidate passed **243 focused tests in 42 suites, with zero failures/errors/skips**, in the isolated workspace. See [VALIDATION.md](VALIDATION.md) for exclusions, source hashes, full-workspace failure and the limits of this result.

## Mission closure matrix

| Mission family / acceptance track | What exists | Current closure |
|---|---|---|
| `amara-whatsapp-deep-repair.md` | Full text, same-row outgoing marker, uncertain rather than click-ack success; historical tests. | Retained; current-device long-message and crash boundaries not fully certified. |
| `amara-whatsapp-origin-groups.md` | Notification-origin routing, independently granted listen/reply/promote, duplicate-name holds. | Source present; route expiry, renamed/duplicate destinations and group-vs-contact collision need device fixtures/canaries. |
| September 5–6 blocker, schedule, rich-autopilot and group-log missions | Per-group settings, cadence and early selector repairs; mixed historical successes/holds. | Superseded by later source where applicable, not blanket resolved. Current-build search failures still observed. |
| September 9 autopilot and schedule/stories | Per-group isolation, group cadence independent of shared caps, photo dispatch path. | Source present; no complete present-build isolation/restart/soak certification. Stories are a distinct effect path. |
| September 10 hardening and group stall | Model fallback, route refresh/listener rebind, same-row photo caption evidence, recovery interval. | Historical successes are limited receipts; old-photo occurrence ambiguity remains open. |
| September 13–14 blocker visibility and WhatsApp core repair | Persistent blockers, shop-scoped drafts/memory, identity/permission checks, command lock repair. | Preserve; live manager-command and shop-change acceptance still open. |
| September 20–22 platform, memory/receipts/follow-ups and queue repairs | Durable drafts, no uncertain replay, bounded queue recovery and conversational memory. | Tested historical source; real authorized reminder, manager consultation round trip and restart boundaries not all certified. |
| Fleet W1-01–08 (`WHATSAPP_ACCEPTANCE.md`) | Inbound dedupe, full-origin checks, multipart/durable reply mechanisms and follow-up scoping have source/tests. | All eight scenario rows require final-build device evidence. Prior W1 checkpoint explicitly left them open; no manufactured live closure. |
| Fleet W2-01–09 | Scoped group payloads, permission checks, shop catalogue recovery, schedule/backoff and blocker isolation. | All nine scenario rows remain acceptance gates. New repairs address part of W2-02/03/05/06/07/09, not completed live evidence. |
| September 25 WhatsApp command-led review | Exact group commands avoid model planner; picker null-text readback; owner-command queue preservation; scoped history. | Earlier planning failures partly superseded. Specific group delivery and delegated manager conversation remain unproven. |
| September 26 employee audit/follow-up | Exact icon-label group search, U+200B readback normalization, bounded draft recovery. | Installed build 90 baseline has some successful group receipts but continued search failures. Not fully closed. |
| WG-01 diagnostics | Truthfulness, cap and selected fields corrected here. | Partial: original-attempt/shop/media binding and actual selector-stage/candidate observations are still incomplete. |
| WG-02 reconciliation | Immutable store collision protection and conservative no-replay guard corrected here. | Open: no certified atomic, scoped, occurrence-specific proof producer or legacy reconciliation workflow. |
| WG-03 navigation | Compatibility and route metadata checks corrected; existing exact-name safeguards retained. | Open: generic failure outcomes and disconnected read-only helpers do not implement the full observed-version fixture matrix. |
| WG-04 scheduling/alerts | Recovery wired, exact due keys, backoff and read-only retirement corrected. | Source tests required; full seven-day fake-clock scenario matrix and live recovery rates remain unproven. |
| WG-05 readiness/metrics | Unknown facts no longer presented as READY; fresh device report. | Partial: TPS unbound; account/UI readiness and exact eligible/dispatch denominators unavailable. |
| WG-06 regression/pilot | Isolated build/test workflow, boundary checks and review artifacts. | Open until integrated release build, authorised canaries, final-build soak and rollback evidence pass. |

The remaining work is specified in [EXECUTION-GATES.md](EXECUTION-GATES.md). No historical mission should be changed to complete merely because this corrective diff passes unit tests.

## Rollout judgment

Do not install a candidate produced by excluding Avatar Ads sources; it is a test harness, not a release artifact. The unmodified full workspace failed compilation in the concurrently authored KeystoreVault. Once that agent completes its work, build the integrated application, run regression and produce a versioned checksum/signing record before considering deployment.

Before external WhatsApp canaries, use specifically authorized test recipients/groups and content. The current review is not authorization to contact customers. TPS needs owner-visible Accessibility recovery under the device recovery runbook before phone-control tests. OPPO readiness alone does not certify WhatsApp behavior.

Require the fleet mission's final-build 24-hour canary and two eligible scheduled group opportunities, followed by its seven-day rollout observation. Track unique effects, uncertainty, wrong-recipient/duplicate events, recovery checks, healthy-group opportunities and queue age separately. Never clear uncertain receipts, disable troublesome groups or reclassify skips to manufacture an improved success rate.

## Later TPS observation

On the owner's subsequent posting-gap report, a fresh TPS dump showed Accessibility **enabled/bound/not crashed**, superseding the earlier disabled observation. Fresh retained journals extend through 2026-09-28T13:15:16Z and confirm a TikTok storage-capacity blocker plus a later Terminal recovery failure. See `mission/tps-posting-gap-20260928/EVIDENCE.json`. This does not establish WhatsApp delivery acceptance or change its feature permissions.
