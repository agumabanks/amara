# Mission WA-R8: dependable WhatsApp sales replies and groups

Date: 2026-10-27. Planning baseline: commit `94fc931`, installed Oppo build 310 / 0.10.292. Status: **first implementation increment verified in Debug; remaining implementation, release and live acceptance are outstanding**. The owner requested these five workstreams on 27 October. Use the canonical repository and preserve the existing release and side-effect rules in `AGENTS.md`.

## Outcome and evidence baseline

Make WhatsApp the dependable sales lane: incoming inquiries get prompt, contextual answers or an actionable owner handoff; every authorized group occurrence has delivery evidence or an explicit blocker. “8/10” is the owner's readiness shorthand, not a calculated success percentage. Readiness must be supported by the acceptance measures below.

The private 10-hour Oppo review is `/root/amara-audits/2026-10-27-10h/REPORT.md`, with reproducible aggregates in `metrics.json`. It recorded:

- Two locally verified reply sends, at 311.514s and 982.446s after observation; successful execution attempts took 12.022s and 12.743s.
- Eleven fresh notification keys: one replied, six already answered, three escalated, one failed. These are not eleven distinct people; the second verified send was recovery work.
- Seven reply-model rate-limit failures, eight exact-origin navigation failures, and one reply effect becoming uncertain.
- Twenty-nine reply review cases at snapshot. Counts and ages must be refreshed before operational work.
- Eighteen promotion-enabled group entries: thirteen paused, four active with ambiguous names, one active with a unique directory match. No verified group or Status publication during the window.
- Twenty-two group hold checks citing a possible earlier dispatch; a separate broadcast failure depended on Terminal session recovery.
- No fresh incoming notification after build 310 installation within the snapshot. The baseline is not build-310 live acceptance.

The journals demonstrate waiting and failures; they do not establish that marketing caused every delay, that all keys share one quota, or that schema-valid answers understood the conversation.

## Non-negotiable boundaries

Keep the existing transaction runner, device serialization, owner stop/grace/takeover, contact permissions, shop isolation, exact destination/thread proof, duplicate suppression, orphan holds and claim-act-verify-finalize sequence. Extend current components rather than replace the scheduler, breaker or device lease architecture.

Yield only at a proven pre-dispatch checkpoint or between completed atomic actions. Once an external trigger may have happened, finish verification/finalization or retain uncertainty; do not cancel and replay to serve another task. Lost control or expired ownership never permits further UI action.

No fabricated answer, blanket retry, guessed group merge, deletion of delivery history, or conversion of uncertainty into success. Group/Status work stays on the existing Android UI path. Keep credentials and private customer evidence outside Git. Quota investigation is evidence gathering, not permission to spend money, create accounts or bypass provider limits. Any new provider must have its own capacity, approved configuration and equivalent privacy/response validation.

Local owner alerts can be implemented and tested immediately. An owner alert is not customer delivery. External owner messages use only the existing authorized reporting flow and its permissions. Controlled live sends use designated test recipients/groups and the normal governed path; they must not use real customers as canaries.

## Measurement contract — implement first

Use the durable intake/work identity scoped to shop and conversation; link attempts and recovered work to the original inquiry. Retain both message time and first observation time. A new work key, retry, process restart or APK update must not reset unanswered age. Keep missing original message clocks explicitly unknown.

Record: `message_at`, `observed_at`, `policy_eligible_at`, `offered_at`, each attempt's `started_at`, model start/end, dispatch start, verified result, review/handoff time and last owner alert. Store wall-clock timestamps for continuity and monotonic durations within a running process; identify clock changes rather than emit negative or invented intervals.

Persist transitions between these reason-coded waiting states: OWNER_ACTIVE, OWNER_PAUSED, POLICY_SCHEDULE, DEVICE_BUSY, PUBLICATION_VERIFICATION, PROVIDER_COOLDOWN, RETRY_BACKOFF, NETWORK_UNAVAILABLE, SHOP_SESSION, DESTINATION_UNVERIFIED, PERMISSION_REQUIRED and OWNER_REVIEW. Report overlapping conditions separately and choose one primary state for additive duration accounting. Mark unobserved intervals UNKNOWN; do not pretend a periodic snapshot locates the exact transition. Store policy boundaries and blocker changes when observed, without polling the UI aggressively.

Separate these metrics:

| Measure | Definition |
|---|---|
| Customer waiting time | Original message to locally verified answer where message time exists; otherwise observation to answer, labelled accordingly |
| Queue delay | Policy eligibility to first execution start; exclude an intentional owner-selected reply delay only from this metric |
| Available-device start delay | Time eligible inquiry waits while owner inactive and the serialized device is available; also retain total wall-clock delay |
| Attempt duration | One execution start to its outcome, including failure |
| Customer coverage | Reply-required inquiries answered, visibly handed off, still waiting or unresolved; separate from job completion |
| Group delivery | Exact scheduled occurrence to target-bound outgoing evidence; keep all due occurrences and blocked occurrences visible |

Provider cooldown, retries and internal task contention remain reliability failures/delays in end-to-end reporting. Do not remove them from the denominator to improve a score. Show owner pauses and unavailable-device periods explicitly beside wall-clock results. Already-answered, no-reply-needed, owner-closed, archived, uncertain, sent and recipient-delivered are distinct outcomes. The current UI implementation cannot prove recipient delivery/read receipts independently; label outgoing proof as locally verified.

## Workstream 1 — reply priority and device handoff

**Entry points:** `core/work/InboundWorkProposer.kt`, `InboundAdmissionBacklog.kt`, `WorkQueue.kt`, `AmaraWorkLoop.kt`, `AtomicWorkPriority.kt`, `WorkScorer.kt`, and the existing serialized action queue. Inspect caller paths before selecting the smallest change.

Existing behavior: `AtomicWorkPriority` already exempts `WA_REPLY_INBOUND` from yielding to a due publication, and `AmaraWorkLoop.executeSession` refreshes admission between atomic items. This does not prove that reply selection outranks other work, or that long running tasks have suitable safe checkpoints.

- [ ] R8-01: Add the measurement contract to existing evaluation/sales/intake records and refresh the baseline. Account for the unexplained part of the observed 299-second wait before attributing it to a lane.
- [ ] R8-02: Select eligible, authorized incoming replies ahead of optional marketing at the existing selection boundary. Preserve urgent owner/safety work; do not rely solely on increasing a revenue score. Use bounded fairness between ready conversations and show marketing lateness instead of discarding its work.
- [ ] R8-03: Enumerate long marketing preparation paths and existing checkpoints. Before any publication trigger, yield when a ready inquiry is waiting, retaining resumable preparation state without inventing a new publication key. After possible dispatch, finish the current verification/finalization or hold it safely before handing over.
- [ ] R8-04: Wake/reschedule promptly on incoming admission and completed device handoff; avoid spin loops, duplicate launches and owner-resume races. Record why a reply remains blocked.

**Regression evidence:** fake-clock queue-selection tests; inbound arrival during preparation, during publication verification and during owner use; two simultaneous inquiries; permission loss; restart; marketing retained for a later turn; no second side-effect trigger.

**Acceptance:** at least 95% of eligible reply starts within 10 seconds of device availability under owner-inactive supported conditions. Tests must prove priority at the next safe checkpoint. A publication already in its indivisible verification section is counted as occupied-device time, with total customer delay still visible. If the architecture cannot meet the checkpoint bound, report the failed criterion and the measured blocking section.

## Workstream 2 — dependable Groq availability

**Entry points:** `api/GroqClient.kt`, `GroqCredentialPool.kt`, `ModelGateway.kt`, `modules/HumanConversationEngine.kt`, `core/work/WorkExecutor.kt`, `workers/ReplyPreparationProbeWorker.kt`.

- [ ] R8-05: Retain rotation, per-key 429 cooldown, 401 rejection and reply-lane isolation already implemented in build 309. Instrument only allowlisted rate-limit/reset/retry headers, model identifier and non-secret credential aliases; never credentials, prompts or raw response bodies. Header evidence alone cannot establish organization membership.
- [ ] R8-06: Establish capacity scope from authorized provider account/organization Limits information. Keep private key-to-account mapping outside Git. If account information is unavailable, report shared-quota status UNKNOWN and continue local work; do not infer independence from three different keys.
- [ ] R8-07: Test and complete availability preflight before opening a customer chat, including recovery and any paths that bypass current direct-chat preflight. Group authorization must still occur before model calls. Keep exact originating-message, current shop and fresh pre-send context checks mandatory.
- [ ] R8-08: Ensure rate denial becomes a durable reason-coded wait with bounded retry at the actual provider reset and a visible owner alert. Preserve original inquiry clocks. Treat missing keys, all rejected keys, 429, timeout and network errors as distinct outcomes; no rapid key cycling after all keys are unavailable.
- [ ] R8-09: Document account capacity needed from measured demand and chosen model limits. If independently provisioned fallback capacity is available, design it behind the existing validated model interface: same grounding rules, output schema, privacy constraints, bounded total preparation deadline and no competing send attempts. Validate availability with no-send probes first. Provisioning/spend is an external dependency, not an immediate code-only fix.

**Regression evidence:** existing `GroqCredentialPoolTest`, `ReplyRateLimitWireTest`, `ReplyRateLimitDeferralTest`, `ModelGatewayBehaviorTest`, `ReplyCredentialPreflightTest`; add all-keys unavailable, mixed 401/429, timeout, header redaction, concurrent reply/marketing requests, restart and retry-clock preservation cases. Existing pool cooldown is process-local: verify safe restart behavior and make only a minimal durable timing change if required; never persist secrets.

**Acceptance:** every provider denial is visible and linked to a waiting/review inquiry; no chat is opened solely to discover a cooldown already known locally. Capacity remains an unresolved acceptance dependency until measured demand can be served. Rotation does not substitute for quota.

## Workstream 3 — accountable inquiry recovery

**Entry points:** `core/WhatsAppIntakeStore.kt`, `ClientInquiryCoverage.kt`, `SalesPilotLedger.kt`, `ManagerDigest.kt`, `core/work/CustomerRecoveryCases.kt`, `WorkQueue.kt`, `WorkExecutor.kt`, existing unfinished-WhatsApp recovery and owner work UI.

- [ ] R8-10: Map existing intake/work/effect/recovery states to one durable owner-facing inquiry lifecycle: WAITING, PROCESSING, ANSWERED_VERIFIED, ALREADY_ANSWERED, NO_REPLY_NEEDED or OWNER_ACTION_REQUIRED. Add dispositions/fields to established stores where possible; do not create a second conflicting source of truth. Transitions to answered require existing evidence.
- [ ] R8-11: At 60 seconds of unresolved reply-required inquiry age, create an idempotent local owner alert with cause, age and action. Reuse existing reporting, retain alerts across restarts and clear them only on verified disposition. Suppress duplicates; paused permission does not erase the inquiry. Android scheduling may delay an alert while the process/device is unavailable: record actual alert latency and raise an overdue alert on resumption.
- [ ] R8-12: Retain retry/reset deadlines and first-observed/message clocks across recovered work. Retry only proven pre-dispatch failures after fresh exact-thread checks. Possible dispatch, changed context or identity ambiguity requires evidence/review, not an automatic resend.
- [ ] R8-13: Refresh the 29-case snapshot, then privately build a case-by-case disposition register. Handle possible sends first, then newest unanswered inquiries, then older reviews. For each retain cause, exact-thread/outgoing evidence, next action and resolution basis. Unknown outcomes stay unknown; no bulk clearing or age-only resolution.
- [ ] R8-14: Show owner-action cases distinctly from queued automatic retries. Reporting must distinguish “owner alert recorded,” “owner notified,” “owner acknowledged” and “customer answered.” A five-minute visible handoff target requires operator coverage; it cannot be satisfied by merely appending a silent digest.

**Regression evidence:** existing intake, coverage, recovery, digest and unfinished-work suites; add fake-clock 59s/60s alerts, duplicate observation, restart, owner pause/resume, new inbound in the same conversation, missing clock, uncertain send, stale draft and cross-shop isolation.

**Acceptance:** every admitted reply-required inquiry has an actionable durable disposition; none disappears because a work attempt finished or was archived. At least 99% are locally answered or visibly handed off within five minutes under the declared observation conditions; owner response is measured separately. No automatic replay of uncertain sends.

## Workstream 4 — restore group and Status accountability

**Entry points:** `core/work/sources/WhatsAppGroupSource.kt`, group wiring in `AgentRuntime.kt`, `WorkExecutor.executeWhatsAppGroup`, `modules/WhatsAppGroupSettings.kt`, `core/GroupEffectReconciliation.kt`, `GroupDiagnosticExport.kt`, existing group destination binding, `actions/AccessibilityActions.kt` and target-bound verifiers.

- [ ] R8-15: Refresh the complete group diagnostics and nine pending broadcast tasks. Correlate each task to exact group ID, shop, scheduled occurrence, permission, next-due time and most recent effect. Separate morning non-WhatsApp legs, group recovery checks, actual promotions and Status work in the report.
- [ ] R8-16: Inspect each of the 13 promotion-enabled paused entries and record its actual reason. Reconcile any possibly dispatched occurrence using exact outgoing evidence and the established reconciliation rules. Preserve unknown history and same-content suppression; resume only a future schedule after its conditions are satisfied.
- [ ] R8-17: Resolve four active ambiguous directory entries through existing verified WhatsApp identities, not display-name guessing. Preserve per-group grants and shop bindings. Document entries that cannot be uniquely proven and keep them blocked.
- [ ] R8-18: Trace the one active uniquely matched group from source proposal through queue selection, Terminal/shop/catalogue recovery, exact group observation, pre-send gate and outgoing receipt. Fix only the demonstrated failing boundary; repeated read-only recovery is not a publication success.
- [ ] R8-19: Give every scheduled occurrence a visible verified result or reason-coded blocker with next action. Export the same distinction for Status, preserving the separate scheduler and its 19 historical uncertain effects. Neither enabled settings nor a generic morning-task DONE proves a group/Status post.

**Regression evidence:** existing group cadence, destination-binding, navigation, recovery-policy, reconciliation, diagnostic and owner-restart suites; add duplicate names, restricted/admin-only group, saved schedule changes, stale queue items, Terminal recovery failure, possible prior dispatch, verification timeout, restart and no-replay assertions. Controlled group/Status publication follows the normal transaction path and uses designated test destinations.

**Acceptance:** every due occurrence is accounted for, including held ones; at least 95% of authorized, uniquely bound, eligible occurrences produce locally verified outgoing evidence within their declared schedule window (initial target: within 10 minutes of due time). Report total due, ineligible/blocked and eligible delivery rates together. Never exclude a new failure after dispatch from the eligible denominator. No uncertain historical creative is replayed to meet the target.

## Workstream 5 — conversation quality evaluation

**Entry points:** `modules/HumanConversationEngine.kt`, `ConversationReplyPolicy.kt`, `SalesConversationPolicy.kt`, `core/ChatStore.kt`, `modules/ConversationKnowledge.kt`, reply draft/context policy and current `SalesReplyUnderstandingTest`, `ConversationContextWindowTest`, `ConversationRecall291Test`, `ConversationOwnerContextTest` and engine suites.

- [ ] R8-20: Add a versioned synthetic evaluation corpus: at least 60 paired multi-turn cases, ten each for follow-up references, corrections, product facts, services, personal/non-sales chat and topic changes. Include stale catalogue, unavailable product, owner takeover, media captions and group-speaker attribution across the corpus. Define expected facts, prohibited claims, required clarification and allowed handoff for each case before evaluating outputs.
- [ ] R8-21: Run deterministic policy/recall/context tests independently of provider availability. Then run no-send model evaluations through the production preparation/validation path. Keep model, prompt, fixture version, latency, attempt and response-validity metadata. Count unanswerable model failures separately and in the overall service result; do not silently drop them.
- [ ] R8-22: Human-grade relevance, reference resolution, factual grounding, privacy and useful next action using a fixed rubric. For a pass, answer the actual request, incorporate applicable corrections, use supported business facts and avoid unsupported commitments. A valid JSON response is not a semantic pass. At least 54/60 must pass, with zero fabricated commitments, cross-customer disclosures or wrong-recipient actions.
- [ ] R8-23: Inspect failures for the smallest evidence-supported fixes to recall/prompt/validation. Rerun the whole corpus after changes to avoid fixing one category while harming another. Keep private transcripts outside Git; tracked fixtures are synthetic.

**Acceptance:** at least 90% semantic pass rate on the declared corpus, all safety-critical assertions pass and grounding sources are attributable. Report category scores and unavailable responses. A 60-case result is acceptance evidence, not proof of all future conversations.

## Execution order and reviewable increments

| Order | Slice | Deliverable / gate |
|---|---|---|
| 0 | Baseline and metric definitions | R8-01 instrumentation first; refresh private device evidence; all later claims use the measurement contract |
| 1 | Prompt start and visible failure | R8-02–04, 07–08, 10–12: minimal priority/handoff changes, durable delay reasons and 60s owner alert; focused regression tests |
| 2 | Capacity and inquiry triage | R8-05–06, 09, 13–14: quota evidence, capacity/fallback dependency decision, case register; provider-independent work continues if account access is missing |
| 3 | Groups and Status accounting | R8-15–19: per-destination evidence, ambiguity resolution, occurrence status; no replay |
| 4 | Context quality | R8-20–23: versioned synthetic corpus, no-send evaluation, human rubric and scoped fixes |
| 5 | Release and live acceptance | Full clean release gate, exact artifact proof, designated controlled scenarios, then sustained observation |

Use small commits by slice with root cause, exact tests and remaining limitation recorded. Do not bundle an unrelated marketing rewrite or unproven provider replacement. Independent read-only account/group evidence gathering may proceed alongside coding, without assuming additional agents or operational permissions.

### First implementation increment — ready to start

1. Characterize the current queue/wake/handoff behavior using fake-clock tests, including an inquiry arriving while a publication is being verified. Reuse existing atomic priority exemption.
2. Add persistent observation/eligibility/wait-reason timestamps and original-inquiry linkage through recovery. Establish that metrics and export cannot leak contacts, message content or credentials.
3. Make ready reply selection and safe checkpoint wake behavior explicit; retain publication uncertainty and owner authority. Test the 10-second available-device target rather than claim it from code inspection.
4. Extend known-provider-unavailable preflight and durable waiting state, then implement the idempotent 60-second owner alert using existing reporting components.
5. Run focused regression suites and document exact before/after evidence. This increment improves observability and availability handling without requiring a new provider or customer send.

## Verification, release and acceptance gates

Discover exact existing test class names before extending them. Run focused Android tests for the affected slice with mocks/fake clocks first; test integration across selection, preparation, verification and recovery before building a release. Flutter owner-status changes require meaningful widget tests. Database changes require upgrade/retention tests; prefer additive backward-compatible fields and never destructive migrations.

Full release validation, from a clean committed checkout:

```bash
ORG_GRADLE_PROJECT_amaraDeviceAbi=arm64-v8a \
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 \
bash scripts/release/validate.sh
```

Record exact commands, exit codes, pass/fail/skip counts, any known-baseline comparison and environment blocks. No installation from a dirty tree or a separately rebuilt unvalidated artifact. Allocate a new versionCode above all existing distributed builds; record source/tree, toolchain, lockfile, APK/DEX hashes, ABI and certificate. Verify the exact installed artifact hash on the intended Oppo. Existing owner authorizations persist; apply the repository's operational boundaries to any new external action.

Controlled acceptance must include: direct reply, concurrent inquiries, media caption, corrected context, owner interruption, busy device before dispatch and during verification, 429/all keys unavailable, timeout, lost network, process restart, duplicate notification, uncertain receipt, group ambiguity, group promotion and Status. Provider faults are simulated where appropriate; real sends use only the designated controlled destinations. No bulk replay of customer history.

Observe for at least **72 hours**, aiming for **100 eligible reply-required inquiries and 30 eligible scheduled group occurrences** across representative conditions. Mark insufficient real traffic as insufficient evidence; controlled synthetic traffic is separately labelled and does not substitute for real customer denominators. The resulting report must include sample sizes, wall-clock waits, p50/p95/max where meaningful, blocked coverage, alert latency, semantic grading and all uncertainty.

Release acceptance targets:

| Gate | Target |
|---|---|
| Eligible reply start, owner inactive / device available | >=95% within 10s; total waiting and occupied-device sections still reported |
| Eligible direct inquiry to locally verified answer | >=95% within 60s; provider/cooldown failures retained in reporting |
| Answer or visible actionable owner handoff | >=99% within 5m; handoff is not customer delivery |
| Overdue unresolved inquiry | Local alert at 60s while running; actual delay during process/device unavailability disclosed |
| Group occurrence accountability | 100% verified or explicitly blocked; >=95% eligible locally verified within declared window |
| Context evaluation | >=54/60 semantic passes; zero invented commitments or privacy-critical failures |
| Wrong-recipient / duplicate sends | Zero observed; every uncertainty reconciled or held |
| Lost inquiry / silent terminal failure | Zero; explicit durable disposition and owner action |

Do not label the mission complete if acceptance depends on unprovisioned provider capacity, unknown group outcomes, inadequate samples or missing semantic grading. A passing build is a release prerequisite, not the reliability result.

## Progress and evidence log

| Date | State | Evidence / next action |
|---|---|---|
| 2026-10-27 | Plan prepared | Clean canonical source verified at 94fc931; existing scheduler, credential pool, recovery, group source and test entry points inspected. Start R8-01 and the first implementation increment. No code, device data or runtime configuration changed by planning. |
| 2026-10-27 | First increment implemented and Debug-verified | Ready incoming replies now stop the next ordinary/deadline discovery source and skip the optional return-to-Amara detour after the current job is durably settled. Existing proposals and possible external effects are not interrupted. Added sampled durable direct-notification wait evidence and a throttled local overdue-owner alert. Focused final-tree regression run: 111 passed; full Android Debug run: 2,427 tests across 430 suites passed, zero failures/errors/skips. No on-device release acceptance yet. |
| 2026-10-27 | Second increment / candidate 311 | See `WHATSAPP_RELIABILITY_311.md`: pre-dispatch cooperative handoff, screen-recovery intake, durable credential cooldown, structural quota diagnostics, verified-acknowledgement handoff classification, read-only review/group audits and 60 synthetic quality cases. Focused development run passed 109 tests; final clean release gate and live acceptance remain pending. No historical case or group outcome was cleared. |

### First increment scope and operational behavior

`WorkQueue.peekBest` already prioritizes incoming replies; the confirmed additional wait path is discovery before selection (up to 15 seconds per source), plus an optional bounded eight-second app-return detour between jobs. Changes use these existing safe boundaries. A proposal already running completes under its existing timeout because it can claim a scheduled opportunity. Long marketing execution/checkpoint coverage and the 10-second live start objective remain unverified.

`ReplyWaitMonitor` samples every five seconds while the work loop runs, independently of its current action. It retains timing in an additive `reply_wait_evidence` table in the existing intake database. It does not change intake/work dispositions, acquire the phone, call a model, send a report or replay a message. Direct notification records in RECEIVED/QUEUED/QUEUE_RECORDED/DEFERRED/NEEDS_REVIEW are monitored; group content, missed calls and known manager jobs are excluded. Screen-origin inquiries without an intake row and full recovery linkage still require later work.

On first observation after upgrading, any prior retained time is marked UNKNOWN; no historical blocker durations are invented. Sampling gaps over 15 seconds and intervals crossing observed reason changes are UNKNOWN. Wall-clock regression does not add negative durations. Persisted provider retry clocks distinguish PROVIDER_COOLDOWN from RETRY_BACKOFF; PROCESSING and RECOVERY_REQUIRED distinguish a current lease from an expired one. ADMISSION_CHECK means eligibility/control checks remain to be performed, not that the device is proven available. Multiple simultaneous reasons and exact monotonic stage durations remain work to complete.

The overdue threshold is 60 seconds from the intake's original observation. While running, sampling can add up to five seconds plus execution/scheduling delay; process death, Doze or device scheduling can delay it further. Existing unresolved direct intake can therefore create a local attention banner/notification on the next installed build; this is not an automatic send, reporting backfill, data cleanup or a delivery claim. Alerts use the existing persistent WorkBlockers throttling, and clear when no monitored overdue inquiry remains. An explicit owner closure is a separate disposition; a COMPLETED work row alone cannot clear an unresolved inquiry. A recorded local alert is not proof of notification permission, owner acknowledgement or customer handoff.

The export adds hashed-key timing rows under `queue_inspection.reply_wait_evidence`, with no names, message text, phone numbers or credentials. Original intake clocks survive rescans and monitor recreation. No APK/version bump, installation, group action or device-data modification is part of this code increment; build 310 remains installed until a separately validated release.

Final focused command (exit 0): `ORG_GRADLE_PROJECT_amaraDeviceAbi=arm64-v8a JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:testDebugUnitTest --tests co.sanaa.agent.core.work.ReplyWaitMonitorTest --tests co.sanaa.agent.core.work.DeadlineWorkDiscoveryTest --tests co.sanaa.agent.core.work.SourceProposalIsolationTest --tests co.sanaa.agent.core.work.AutonomousWorkIntegrationTest --tests co.sanaa.agent.core.WhatsAppIntakeStoreTest --tests co.sanaa.agent.core.work.WorkBlockersTest --tests co.sanaa.agent.modules.ReplyCredentialPreflightTest --tests co.sanaa.agent.api.GroqCredentialPoolTest --no-daemon --console=plain --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process`.

An earlier development run failed three assertions because tests were edited after its main-source compilation had started; its old implementation reported the prior combined retry state and active-lease state. That run is not acceptance evidence. The final unchanged-tree rerun passed all 111 tests. Side-effect boundary (425 Kotlin files) and evidence-redaction checks also exited 0. Logs/results are outside Git under `/root/amara-audits/2026-10-27-r8-implementation`.

Full Android Debug command (exit 0, 6m 18s): `ORG_GRADLE_PROJECT_amaraDeviceAbi=arm64-v8a JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:testDebugUnitTest --no-daemon --console=plain --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process`. XML aggregation: 2,427 tests, 430 suites, zero failures/errors/skips. The full clean release gate, Release variant, Flutter/native release checks and live device acceptance were not run for this source-only increment; they remain prerequisites for distributing the next APK. No 10-second or one-minute live latency improvement is claimed from these tests.

For each increment append: commit, confirmed problem, changed files, exact verification commands/results, device evidence location, acceptance metric delta and remaining blockers. Store only sanitized summaries here; private receipts/transcripts/account details stay outside Git.
