# What is holding Amara back?

**Business readiness audit · 27 December 2026 · Build 554 (0.10.533)**
[Main at 5ddf661](https://github.com/agumabanks/amara/tree/5ddf6612e414d13a8cdec6e94c47d90f76be9be1) · [Validated source at b073870](https://github.com/agumabanks/amara/tree/source/build-554) · [Earlier workspace](https://github.com/agumabanks/amara/tree/archive/workspace-250-20261227)

**Keep 554 as the base. Make one paid order flow reliably from Soko to the owner's daily report before expanding automation.** Amara already knows how to read an order, recognize some inquiries, protect a delivery, and produce a brief. Those pieces do not consistently share the same shop, product, customer, transaction and delivery evidence. Today a manager can hear about a paid order while the planner receives no order data. A retry can count one invoice twice. A nearby customer message can earn full direct credit for a sale.

The practical test for a business manager is whether it can answer **what sold, what Amara actually did, what remains uncertain, and what to do next** with evidence the owner can inspect. Build 554 is useful for supervised work. I would hold back automated sales claims, campaign optimization and wider proactive outreach until the first three findings pass their acceptance tests.

## Decision list

P0 blocks reliance on the affected outcome. P1 limits the quality of day-to-day decisions. P2 concerns maintenance and repeatability. These priorities describe impact, not observed incident counts.

| ID | Priority | Business consequence | Evidence | Next decision |
| --- | --- | --- | --- | --- |
| A1 | P0 | A retry can inflate sales. A shop switch can mix reporting context. | Retry reproduced, scope risk from code | Give each sale a stable identity within a shop |
| A2 | P0 | A planned WhatsApp follow-up cannot pass the current checks. The queue can look healthier than it is. | Producer and executor traced, guard reproduced | Repair the handoff and keep all authorization checks |
| A3 | P0 | A paid Soko order can reach the manager without reaching the commercial ledger or plan | Production call sites and snapshot traced | Connect a read-only order feed after A1 |
| A4 | P1 | The owner can get inconsistent totals and too much credit assigned to Amara | Attribution reproduced, queries traced | Use one report definition and require linked evidence |
| A5 | P1 | A better opportunity can lose to an earlier one. Experiments measure limited safety signals. | Ranking and experiment code traced | Rank all eligible candidates on measured data |
| A6 | P1 | An overdue campaign slot can look like future work. Status delivery remains unproven in field evidence. | Counter reproduced, dated phone records | Show overdue proof separately and preserve holds |
| A7 | P1 | The two phones and backend cannot be assumed to share the same current state | Source comparison and historical records | Verify read-only health and receipt contracts per device |
| A8 | P2 | CI is red and local release checks can miss lost coverage | CI, fresh local checks and script review | Restore green CI and test business workflows across components |

## Evidence and remedies

Paths beginning with `core/`, `modules/`, `workers/`, `actions/`, `api/` and `MainActivity.kt` are relative to [the Kotlin source root](https://github.com/agumabanks/amara/tree/5ddf6612e414d13a8cdec6e94c47d90f76be9be1/app/src/main/kotlin/co/sanaa/agent). Line numbers refer to the audited commit.

### A1 · A retry can become a second sale

The owner form parses a number and sends no event time. The Android bridge converts it to a whole number and supplies the current clock time. Revenue ingestion includes that time and the amount in a hash appended to the sale reference. Both duplicate checks then use identities that change between retries. A fractional value can also be truncated at the bridge.

| Synthetic submission | Result in compiled build 554 logic |
| --- | --- |
| Invoice TEST-1, UGX 10,000, time 1,000 ms | Recorded |
| Same invoice, amount and time | Refused |
| Same invoice and amount, time 2,000 ms | Recorded |
| Active total | **UGX 20,000 for one invoice** |

The JVM probe called the compiled ingestion and metric classes with an in-memory store double. A separate SQLite simulation used the tracked table definition and mirrored key calculation. Both produced two rows. This establishes a repeatable defect in the tested path. No customer accounts were examined and the frequency in real records is unknown.

**Shop isolation is a separate risk.** The revenue database has a globally unique sale reference, sales queries filter by time and optionally state, the daily plan lookup uses the day, and policy is a singleton. Some chat keys and Soko records already carry shop identity. That alone cannot isolate every revenue read or previously saved plan when the shop changes. No cross-shop exposure was observed.

**Fix first.** Key the record by verified shop, source system, record type and stable source ID. Store evidence hashes and observation times separately. Repeated evidence should return the existing receipt. Changed totals should create a reviewable revision. Match an owner entry, payment and order for the same sale before summing them. Reject invalid or fractional UGX explicitly. Migrate only records with provable ownership and keep ambiguous legacy rows for review. Scope policies, consent, actions, plans, briefs and aggregate queries consistently.

**Pass when** concurrent and offline retries, restarts and two phones yield one sale per shop. The same invoice ID at another shop stays separate. A refund or correction changes the net amount exactly once. Switching shops cannot reuse the previous plan.

Sources · `flutter_ui/lib/screens/commercial/commercial_screen.dart:367–379`, `flutter_ui/lib/bridge/agent_channel.dart:663–676`, `MainActivity.kt:2571–2583`, `core/commerce/RevenueIngestion.kt:107–115,139–156`, `RevenueMetricEngine.kt:167–176`, `core/AmaraMemory.kt:998–1011,1042–1055,1112–1140`, `core/commerce/RevenueModel.kt:372–397,760,835–885`.

### A2 · Planned follow-ups lose the evidence needed to send safely

1. The commercial runner extracts a product but offers work containing only the target, message and commercial action ID. The executor checks the current shop, scoped conversation, source of the lead and expected follow-up count. The commercial producer omits required fields. The separate client coverage producer supplies those fields.
2. The runner marks the commercial action queued without interpreting the queue result. Deduplication, capacity deferral and rejection need different outcomes. An early executor exit can leave the commercial view stale.
3. Even when the earlier checks pass, the shared final guard receives a null product. In an otherwise eligible synthetic test, the guard blocked it. The same policy allowed the approved product. The meeting reminder route uses this guard too. This finding concerns those paths and says nothing about whether an ordinary inbound reply succeeded.
4. The executor passes today's count twice. The guard adds the two numbers. One previous message exhausted a synthetic cap of two. Another workflow preflight looks up the first matching customer action for a product. The consent lookup can accept any permitted product for that channel when asked with a null product.

**Fix together.** Use one validated work builder for the exact shop, conversation, product, source, lead revision, action and approved draft. Recheck live product-specific consent, quiet hours, opt-outs, ownership, account state, delivery holds and limits at dispatch. Count distinct verified sends for the day and the configured frequency window separately. Bind a reminder to its confirmed commitment and authorization. Keep it held when that proof is missing. Never invent a product or loosen the policy. Reflect each queue outcome in the commercial action record.

**Pass when** one eligible synthetic case reaches a fake sender once, and a duplicate, full queue, expired grant, wrong product, shop change, opt-out, owner takeover, changed meeting or unresolved delivery each produces zero extra sends and a clear reason. Exercise both work producers and the final preflight.

Sources · `workers/CommercialCycleWorker.kt:97–113`, `core/work/sources/WorkSources.kt:58–75`, `core/work/WorkQueue.kt:156,275–281,387–409`, `core/work/WorkExecutor.kt:392,410,639–662,732–763,793–833`, `core/AgentRuntime.kt:242–266`, `core/commerce/OutreachGuard.kt:33–63`, `CommercialPolicy.kt:162–180`, `RevenueOperatorRuntime.kt:91–95`, `RevenueModel.kt:835–842`.

### A3 · The order notification and the daily plan diverge

The manager monitor baselines current orders and reports selected later changes. The daily snapshot uses recent approved product names and open opportunities. It supplies empty orders, bookings, sales signals, inbound inquiries, weak listings and campaign analytics. Close-out receives no daily lessons from this runner. Inbound observations also arrive separately through the conversation engines. The ledger can still contain manual sales and inquiries.

The production Kotlin scan found definitions without callers for the Soko order/booking, POS, payment, refund, actual cost, campaign touch and delivery observation methods in `RevenueIngestion`. The daily cycle does not read `snapshot.orders` or `snapshot.salesSignals`. Simply filling these lists would leave the missing behavior in place. Other posting receipts and reporting systems exist outside this ledger.

**Recover selectively from the archive.** Bring forward the checks and test cases in [CommercialEvidence.kt](https://github.com/agumabanks/amara/blob/archive/workspace-250-20261227/app/src/main/kotlin/co/sanaa/agent/core/commerce/CommercialEvidence.kt#L26-L48). Validate signed shop context, stable order and buyer identity, explicit payment state, recognized delivery state, product identity, valid time and positive whole UGX. Verify the current server actually supplies line count and these fields. A repeated basket total must never be assigned to the first product. Keep multi-line product attribution unknown until line amounts reconcile. Distinguish creation time from payment time.

**Pass when** an anonymized order advances from pending to paid, reappears on both phones and later receives a refund. The monitor, ledger, product report and next brief agree at every step. Missing data, stale data and confirmed zero sales are distinguishable. Declined, ambiguous and mismatched orders stay out. Start with fixtures and a read-only comparison. Avoid automatic historical imports.

Sources · `modules/ManagerOrderMonitor.kt:12–29`, `api/SokoApiClient.kt:32,107–138`, `workers/CommercialCycleWorker.kt:127–152`, `modules/HumanConversationEngine.kt:294–310`, `modules/ConversationEngine.kt:57`, `core/commerce/RevenueIngestion.kt:83–230`, `core/commerce/DailyCommercialCycle.kt:108–184`, `core/growth/MarketGrowthReview.kt:12–79`.

### A4 · A customer message can earn full direct sales credit

Close-out requests direct reply attribution. The lookup takes the last inbound conversation matching contact name and time. It can return up to 200 characters of message text. There is no required matching product, campaign, verified Amara action or specific reply link in that lookup. A synthetic callback supplied **“What time do you open?”** before a shoe sale. The compiled metric engine returned **DIRECT with confidence 0.8** and copied the question into the evidence description. The dashboard sums the entire direct sale amount and can return part of the description. This is a risk of misleading credit and unnecessary message retention. It does not establish an external disclosure.

Weekly sales on the dashboard start at local midnight six dates ago. Close-out uses the preceding 168 hours. Monthly profit uses calendar month to date in one view and 30 days before today's midnight through now in the other. The same records can produce different answers.

**Fix and verify.** Agree on one time zone and explicit period boundaries across summaries. Keep total sales separate from direct, influenced and unattributed sales. Require a shop, customer, product and verified action link for direct credit. Use a campaign reference and relevant evidence for influence. Default to unattributed on ambiguity. Preserve unknown profit when costs are incomplete. Replace message fragments with restricted evidence IDs. Test unrelated replies, same names, two products, month boundaries, refunds and delayed evidence. The three attribution categories must sum to net eligible sales for the same period.

Sources · `core/commerce/DailyCommercialCycle.kt:292–309,376–388`, `RevenueModel.kt:530–537`, `RevenueMetricEngine.kt:270–311`, `RevenueDashboard.kt:29–55,95–108`.

### A5 · The planner has too little information to choose what sells

The morning cycle supplies fixed values for listing quality (0.6), intent (0.5), historical conversion (0.1), campaign performance (0.3), risk and fatigue (0.2 each), and cost (UGX 500). Price and margin are missing. Follow-ups are treated as due and unanswered. The loop spends the available global budget before sorting. Under a small cap, a better candidate later in the input may never compete.

Experiment close-out divides suppressions since start by actions across several states, including planned actions, without isolating verified exposure to this experiment. It can derive confidence from distance to a stop-loss threshold. That can describe a safety signal. It cannot show that one strategy produced more sales.

**Fix and verify.** Use observed stock, recency, unanswered status, known costs and product-level outcomes. Surface missing inputs. Rank the full eligible set before allocating the remaining budget and recheck constraints on selection. Shuffling input order should yield the same winners. Show the owner the top reason and the evidence date. Keep safety metrics separate from outcome comparisons. Test against a simple baseline on held-out historical periods, with zero exposure reported as insufficient evidence. No live campaign is needed for these checks.

Sources · `core/commerce/DailyCommercialCycle.kt:140–180,394–438`, `OpportunityRanker.kt:59–85`, `ExperimentEngine.kt:115–122,147–170`.

### A6 · A campaign can hide an overdue proof check

An isolated four-slot, 24-hour campaign, one hour after start, reported **four pending** with the first slot claimed or queued and its 30-minute window elapsed. On completion the same unresolved first slot became uncertain and the three empty slots became missed. The existing tests intentionally allow late proof. No delivery was falsely marked verified in this test.

**Add a read-only overdue indicator.** For each destination show scheduled time, device, last attempt, proof state, elapsed time and reason for a hold. Keep overdue as a subset of pending so totals balance. Accept late evidence only for the exact slot and destination. Duplicate or conflicting events must never count twice or trigger replay. The existing event outbox and backend distribution evidence are good starting points.

The [26 December field record](https://github.com/agumabanks/amara/blob/5ddf6612e414d13a8cdec6e94c47d90f76be9be1/Amara-360-completion-mission/WHATSAPP-2026-12-20.md) describes the preceding 48 hours while both phones reported 553 at the check. TPS had **5 of 6** verified group broadcasts, **15 of 15** Group Status dispatches uncertain, and 15 personal media Status starts with zero dispatches and 14 audience warnings. The Group Status gaps were 12 missing viewers, two missing artwork checks and one missing time. This is historical evidence of a verification problem. It cannot establish whether those posts reached an audience. OPPO had no events for those operations in that interval.

**Pass when** saved phone fixtures can distinguish missing viewer, wrong artwork, stale time, conflicting audience and genuine late proof. Keep all existing delivery holds. Require a future independently authorized receipt before claiming live recovery.

Sources · `core/promote/PromoteProgress.kt:14–30`, `PromoteProgressTest.kt:22–58` in the matching test tree, `MainActivity.kt:1354–1409`, `flutter_ui/lib/screens/promote/promote_screen.dart:604–652`, `core/work/AgentEventOutbox.kt:54–81,175–297`, `backend/fleet/app/Services/AmaraDistributionEvidence.php:60–94`.

### A7 · Two phones need independent, current evidence

| Phone | Last relevant evidence in the reviewed 26 December record | Still unknown today |
| --- | --- | --- |
| TPS450M | Build 554 installed with matching APK hash. Process, services, accessibility and notifications were present before a disconnect during health export. | Retained settings, schedules, previews and a complete fresh work cycle |
| OPPO CPH1933 | Build 553 observed, session review flagged and main WhatsApp switch off | Subsequent build, current account eligibility and service health |

These are dated records. This audit did not connect to either phone. A quiet device cannot be classified healthy from an absence of errors.

The current app already registers, syncs config and events, coordinates publication and sends health records. The archived `api/FleetCommandExecutor.kt` and `FleetCommandChannelTest.kt` contain useful status and queue reporting ideas. No matching `ask_status` or `queue_snapshot` consumer appeared in the current production Kotlin scan. Staged server files and the surrounding Laravel installation must be verified against the actual deployed contract. The six-file `services/live-commerce` tree contains only configuration under `src`. Exclude it from claims of working automation.

**Recover read-only reporting first.** Bind each response to the correct phone, shop, build, request and freshness window. Test stale, duplicate, offline and wrong-device responses. Report last verified work, holds and reason for inactivity separately. Preserve owner control over access, audience, posting and Android consent. Leave remote execution and queue-clearing features out of this recovery.

Sources · `api/BackendSync.kt`, `backend/fleet/`, `amara-intel-staging/`, [archived executor](https://github.com/agumabanks/amara/blob/archive/workspace-250-20261227/app/src/main/kotlin/co/sanaa/agent/api/FleetCommandExecutor.kt), `Amara-360-completion-mission/WHATSAPP-2026-12-20.md:24–32`.

### A8 · The checks need to follow complete business workflows

[GitHub Actions run 52010403501](https://github.com/agumabanks/amara/actions/runs/52010403501) passed the Android debug job and mission guards. The Flutter job failed at the Dart formatting check. The same 28 of 112 files failed the local check. The full traceability step in CI is informational and tolerates a nonzero result. The release summarizer accepts a minimum of 2,145 tests per Android variant, compared with 3,618 in the 554 validation. The validation script records the Gradle exit code and inspects log patterns without directly requiring a zero exit while both known failure lists are empty. This is a risk for future releases. The reviewed 554 results were green.

**Fix and verify.** Apply formatting separately. Require successful build and test commands, fresh test reports and a reviewed test inventory. Check a deliberately incomplete report and a nonzero Gradle exit in an isolated validator test. Exercise A1–A6 across the Flutter bridge, work producers, actual SQLite migrations and fake external adapters. Require fixtures for rejection and success. Keep the tests reproducible without a live device or posting permissions.

**Maintenance.** `AccessibilityActions.kt` (5,367 lines), `MainActivity.kt` (3,134), `WorkExecutor.kt` (2,862), `settings_screen.dart` (2,675) and `AmaraMemory.kt` (2,511) concentrate many responsibilities. Extract one tested handoff at a time as the relevant defect is fixed. Keep the existing side-effect boundary. Historical mission folders contain four old APKs and device evidence. Classify them for restricted retention and redaction before any redistribution. The scoped redaction scan cannot certify every historic file. Preserve renderer fixtures and source history.

Sources · `scripts/release/summarize_android.py:13`, `scripts/release/validate.sh:24–36`, `docs/KNOWN_FAILING_ANDROID.json`, `.github/workflows/`, `README.md`.

## Recommended development sequence

| Milestone | Work | Evidence for accepting it |
| --- | --- | --- |
| 1 · Trust the numbers | A1, then A3. Make the order importer read-only against fixtures. Correct A4 report periods and weak credit. | One order, two device observations, one sale, one refund. Ledger and brief agree. A generic question earns no direct credit. |
| 2 · Trust the actions | A2 and A6. Preserve opt-outs and unresolved holds. | One eligible fake dispatch, zero unauthorized sends and a readable reason for every held or overdue item. |
| 3 · Trust the daily report | A7 and the remaining A4 evidence links. | Owner sees each phone's freshness, top products by units and net sales, unanswered leads, verified work, holds, data gaps and next decision. |
| 4 · Improve decisions | A5. Compare recommendations with a simple baseline offline. | Report outcome, sample size, uncertainty, missed opportunities and customer safety separately. No efficacy claim with insufficient observations. |

Run A8 alongside the first milestone. Keep the working 554 posting protections and creative tools. The best pieces to recover from 250 are the order validation tests, read-only fleet reporting and destination-level delivery explanations. Compare any preview changes with the current renderer before adoption. The current `actions/CommercialTitle.kt:11–61` measures rendered text, enforces a two-line limit and requests weight 900 on modern Android. This shared helper alone cannot prove every preview, poster, motion frame or export conforms. Test verbose names, explicit breaks and unbroken identifiers across placements with real 900 or 800 fonts on both phones. Preserve the full catalogue title, important identifiers and factual claims.

## Audit coverage and limits

- Inventoried and hashed **2,507 tracked files** at the commit above, including 2,343 text and 164 binary files. The scan included Android, Flutter, native code, backend, services, staging trees, scripts, docs, archived files and mission evidence. Reviewed high-impact paths in depth. Binary inventory does not imply manual inspection of every image or APK. Excluded ignored files, secrets, other repositories and live customer records. Compared selected earlier sources separately.
- The Android app, Flutter, backend, Gradle directory and release scripts match the validated 554 source tree. Root documentation, workspace tooling and history differ. Build 250 remains archived. No replacement of 554 is needed.
- Searched 598 production Kotlin files, 601 Kotlin test files and 48 Dart library files. All 165 distinct literal Flutter method calls had name matches in Kotlin. A name match cannot prove payload compatibility. Static call counts cannot prove runtime reachability.
- Fresh Flutter analysis passed and **253 tests passed**. Formatting failed as described above. No automatic formatting was applied.
- **48 PHP tests passed with 534 assertions** across publication (23), learning (9), Promote (12), fleet (2) and studio (2). The runs used the host Laravel dependencies and test fixtures. The first isolated copy omitted a layout fixture. The complete Promote rerun passed with all fixtures. These tests do not establish which server revision is deployed.
- **44 Python tests passed** across learning (26), evaluation (4) and reconciliation (14). The existing historical reconciliation set contains unresolved outcomes. Native sanitizer checks passed in five groups. Syntax checks covered 58 PHP, 37 Python and 15 shell files. Side-effect boundary and scoped redaction checks passed, including rejection of three deliberately unsafe fixtures. Git connectivity passed.
- **Android evidence** comes from the current GitHub debug job and the earlier 25 December build 554 validation of 3,618 passing tests per variant, with zero skipped, failed or errored. The full Android suite was not rerun locally in this audit. No tracked Android instrumentation suite was found under `app/src/androidTest`.
- Fresh isolated probes used compiled debug classes from the matching 554 checkout, synthetic records and an in-memory substitute for the Android revenue store. The SQLite schema check was independent. These are targeted reproductions, not device or production transaction tests.
- This was a repository audit. No application behavior, account state, release, device installation, audience, delivery or campaign was changed.
