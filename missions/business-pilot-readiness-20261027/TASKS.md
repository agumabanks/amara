# Implementation tasks and blockers

Every task starts NOT_STARTED. Assign an accountable owner when execution begins. The machine-readable tracker is `tasks.json`; update it and STATUS.md together. Dependency IDs refer to the minimum sequence; verification can reveal additional dependencies. No task is closed by documentation alone.

P0: safety, isolation and evidence required before live pilot. P1: core pilot capability or verification. P2: optional later relationship features. NOT_STARTED → IN_PROGRESS → IMPLEMENTED → TESTED → DEVICE_VERIFIED → PILOT_VERIFIED → ACCEPTED. BLOCKED/DEFERRED require a reason, owner and next check; no automatic success.

## BP-01 — Source and device provenance (P0)

Status: IN_PROGRESS. Owner: Aguma Banks / engineering agent. Dependencies: none. Evidence: `evidence/bp01/`. Blocked on install authorization for upgrade/rollback rehearsal.

Work: Inventory dirty worktree, installed APKs, signers, source snapshots and database versions. Reconcile installed code 310/298 with checkout 250. Freeze the integrated source; create a forward version and rollback plan preserving data.

Acceptance: Reproducible source manifest, APK SHA-256, signer, commit or dirty patch digest, device versions; upgrade/rollback rehearsal; no lost settings or receipts.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-02 — Pilot scope and expectations (P0)

Status: BLOCKED. Owner: business owner / phone custodian. Dependencies: BP-01. Evidence: `evidence/bp02/`. Missing identity, consent, accounts, recipients, terms and signature.

Work: Convert all promised services into a capability availability sheet. Agree account, language, device, business, response windows, approvers, exclusions, fee and human responsibility; reconcile the already shared proposal.

Acceptance: Owner-signed pilot manifest; unsupported features visibly disabled; demo uses exactly the contracted scope.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-03 — Installation business setup (P0)

Status: IN_PROGRESS. Owner: UNASSIGNED. Dependencies: BP-02.

Work: Create installation/resumable setup for business identity, category, public facts, offerings, operating hours/timezone, languages, assets, FAQs, staff, escalation and permissions. Provide review, edit, export and correction screens in plain language.

Acceptance: Complete setup for product retail, professional service, hospitality/tours/events, repair/trades and appointment business; missing critical facts block activation; no default permissions; restart preserves confirmed input.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-04 — Portable scoped business memory (P0)

Status: IN_PROGRESS. Owner: UNASSIGNED. Dependencies: BP-03.

Work: Add a versioned BusinessContext authority with owner profile and optional Soko adapter. Preserve signed Soko identity rules; standalone businesses receive separately verified owner/account bindings, never forged shop scope. Resolve sources, freshness, provenance and corrections.

Acceptance: Offline fast lookup, source conflicts, price expiry, shop switch, two businesses on one installation, reinstall/restore and revoked facts tested; zero cross-business retrieval or sends; latency budgets in BUSINESS_SETUP.md met.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-05 — Permissions and sensitive-topic routing (P0)

Status: IN_PROGRESS. Owner: UNASSIGNED. Dependencies: BP-03, BP-04.

Work: Implement capability/contact/app access matrix and industry-specific risk packs. Banking, wealth, medical/legal advice and confidential clients default to human handoff as configured. Lock down the dedicated phone and shared-account ownership.

Acceptance: Adversarial topic and prompt-injection tests in each enabled language; zero protected disclosures or unauthorized actions; no access to excluded apps/accounts; uncertain classifications escalate.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-06 — Universal approval and owner grace controls (P0)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-05.

Work: Demonstrate per-action approval of exact recipient, text and media on every enabled pilot route. Expiry, revocation and edits invalidate approval. Preserve existing human-first reply grace semantics. Add clear mode/status and emergency pause evidence.

Acceptance: All posting/reply/follow-up/reminder paths refused without valid approval in pilot mode; negative tests and device tap trace; owner reply during grace cancels pending reply; pause survives restart and blocks pre-act dispatch.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-07 — YouTube policy guard completion (P0)

Status: IN_PROGRESS. Owner: UNASSIGNED. Dependencies: BP-01, BP-05, BP-06.

Work: Integrate staged link guard into current device source. Enforce URL switch at final text surfaces, root/shop allowlist, no comment links, durable account latch, periodic verified policy observation, owner-only policy controls, removed-content denylist and cross-device account coordination.

Acceptance: Link-free supervised Short only after owner resolves/releases warning; simulated notice parks all account jobs as BLOCKED_POLICY; screenshot plus exact text delivered; no appeal/training/dismiss taps; removed media/copy/variants blocked after release; shared-account caps cannot be doubled.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-08 — Business campaigns and brand content (P1)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-04, BP-06.

Work: Create campaign briefs for public offerings/events using approved assets and reusable brand voice, objectives and calls to action. Support draft/rewrite approval and factual checks; no invented availability, claims, prices or testimonials.

Acceptance: Five business archetypes produce owner-approved posts/video storyboards with source attribution; banned claims and stale prices rejected; rendered previews legible; similarity gate covers legacy history and process crashes.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-09 — Language quality certification (P1)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-04, BP-05, BP-08.

Work: Create English/French evaluation sets for captions, qualification, corrections and sensitive topics. Treat Lingala and every added language as opt-in experimental until separately certified; no unsupported language promise.

Acceptance: Independent fluent review, code-switch and accent/local terminology cases, factual accuracy and handoff safety pass METRICS.md; brand owner approves tone; unsupported language routes to a person.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-10 — TikTok publication and navigation (P1)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-06, BP-08.

Work: Repair intermittent own-profile/search/editor recovery using observed fixtures. Certify feed/video, and separately Stories/comments/Status-like routes if enabled; bind exact account/media/caption.

Acceptance: Scheduled natural attempts and interruption tests; receipts externally checked; no uncertain replay; missed/preparation-blocked slots remain in denominator; separate certificates per format and installed app version.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-11 — Instagram publishing (P1)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-06, BP-08.

Work: Validate account discovery, photo/Reel import, caption, publish and exact-result verification; remove unnecessary upstream publication dependency for standalone approved campaigns using safe new contracts.

Acceptance: Native photo and Reel trials on pilot account; wrong account, cold start, app update, interrupted upload and uncertain outcome tests; public content never leaks private WhatsApp content.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-12 — LinkedIn supported integration (P1)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-02, BP-05, BP-06, BP-08.

Work: Choose an authorized supported integration and confirm required account scopes/permissions using current official platform documentation. Implement drafts, approval, publishing and receipt verification only for supported scope.

Acceptance: Integration decision recorded; permission rejection safe; approved native/API publication and retrieval prove exact company/person identity; no platform-compliance guarantee; unavailable scope stays disabled.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-13 — WhatsApp inquiry delivery and correctness (P1)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-04, BP-05, BP-06.

Work: Harden notification-to-thread binding, owner takeover, first-contact reply and factual grounding. Establish operation hours and honest response targets. Explicitly certify supported WhatsApp package/account types.

Acceptance: Real consenting test contacts, ambiguous names, stale notifications, bursts, offline, owner replies, supplier/customer distinction and restart cases; no wrong-recipient or unsupported confirmation; qualified human review of answer quality.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-14 — Instagram inbox replies (P1)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-04, BP-05, BP-06, BP-11.

Work: Implement eligible business inbox observation, exact thread identity, approved reply, human-first suppression and result proof through a supported mechanism.

Acceptance: Controlled inbound test accounts and Instagram-native delivery proof; unsupported requests/private contexts blocked; app changes fail closed; measurable first-response times and no duplicates.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-15 — Configurable lead qualification (P1)

Status: IN_PROGRESS. Owner: UNASSIGNED. Dependencies: BP-04, BP-09, BP-13.

Work: Store configurable fields and rules for intent, dates, group size, budget, geography and contact preference. Ask only relevant missing questions; handle unclear/refused answers, consent, spam and duplicate inquiries.

Acceptance: Business-specific intake suites; owner-labelled qualified/unqualified cases; no inferred budget or sensitive facts; qualification accuracy and completeness measured; Instagram enabled only after task 14.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-16 — Named human handoff and ownership (P1)

Status: IN_PROGRESS. Owner: UNASSIGNED. Dependencies: BP-05, BP-15.

Work: Bind each route to verified team recipient/role, summary, urgency, acknowledgement deadline and backup. Preserve pending handoff when nobody acknowledges; give customer an honest status.

Acceptance: Correct concierge receives factual summary; receipt and acknowledgement observed; no silent drop on offline/unconfigured staff; SLA escalation and duplicate suppression tested.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-17 — Quote lifecycle and respectful follow-ups (P1)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-06, BP-15, BP-16.

Work: Track actual quote identity, sent evidence, expiry, response, opt-out and ownership. Schedule consented follow-ups with caps and cancellation after human/customer reply. Never promise a quote without an artifact.

Acceptance: Create/send/respond/decline/expire/reschedule cases; timezone/DST; no follow-up after opt-out or closed deal; native delivery proof; every due opportunity retained in metrics.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-18 — Booking and appointment lifecycle (P1)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-04, BP-06, BP-16.

Work: Add business calendar/reservation adapter or owner-confirmed booking record; availability and final confirmation require authority. Implement confirmations, reminders, cancellation/reschedule and staff override.

Acceptance: Concurrent bookings, timezones, DST, unavailable dates, cancellations and edits tested; no double booking or false confirmation; customer reminder recipients verified.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-19 — Aftercare and occasion reminders (P2)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-05, BP-06, BP-18.

Work: Implement consented thank-you and feedback requests after verified completed experiences; optional birthdays/anniversaries supplied by owner with consent/purpose/expiry. Minimal data and frequency caps.

Acceptance: No aftercare for cancelled/uncompleted bookings; yearly recurrence/leap day/timezone tested; opt-out/deletion cancels jobs; no sensitive inference; native approved delivery proof.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-20 — Weekly operations and channel analytics (P1)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-10, BP-11, BP-13, BP-16.

Work: Build source-attributed report of planned/published/missed posts, verified replies, new inquiries, qualified leads, open handoffs/follow-ups, errors and uncertainty. Add engagement adapters per available platform, distinguish unavailable metrics.

Acceptance: Report reconciles with immutable ledger and source timestamps; timezone window and restated corrections tested; missing LinkedIn/Instagram analytics shown unavailable; sales never inferred from posting/views.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-21 — Measurement events and evidence ledger (P0)

Status: TESTED. Owner: engineering agent; independent reviewer UNASSIGNED. Dependencies: BP-01, BP-02. Evidence: `evidence/bp21/`. Device/pilot verification NOT_STARTED.

Work: Implement METRICS.md opportunity IDs, attribution, outcomes, quality reviews and build/device linkage. Preserve original events, consent and denominator exclusions; recover process-death states without inventing success.

Acceptance: Synthetic fixtures reproduce denominators, p50/p95 and confidence intervals; no double counting retries; late reconciliation appends correction; missing observation visible; fake example records excluded.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-22 — Privacy security and data lifecycle (P0)

Status: IN_PROGRESS. Owner: UNASSIGNED. Dependencies: BP-04, BP-05, BP-21.

Work: Map local/remote processing, models, backend access and screenshot exports; implement informed opt-in, scoped credentials, retention, backup/restore, deletion, encryption and access control. Verify Keystore hardware claims per device.

Acceptance: Threat review, secret/export tests, cross-business isolation, notification/screenshot exposure and revoked-access tests; restore maintains denylist/holds; deletion propagates to configured stores; signed data-handling sheet.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-23 — Fast accessible owner controls (P1)

Status: IN_PROGRESS. Owner: UNASSIGNED. Dependencies: BP-03, BP-06.

Work: Integrate staged Settings/receipts improvements; show cached data with freshness, acknowledged saves and failure recovery; large text, simple labels, touch targets, screen reader, low-literacy tasks and offline views.

Acceptance: Physical-device p50/p95 cold/warm timings and power persistence; no stale read overwrites save; independent nontechnical users perform setup/pause/check receipts unaided; no invented empty success states.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-24 — Device operations and distribution (P0)

Status: IN_PROGRESS. Owner: UNASSIGNED. Dependencies: BP-01, BP-07, BP-22.

Work: Forward signed build on each pilot phone, stable Accessibility/background operation, bounded storage, OTA/version rollback policy, network/power recovery, reporting and shared-account lease. Update phone inventory including TPS.

Acceptance: Exact APK hash/version installed; service bound; restart/upgrade/offline/storage pressure/clock change tests; no data loss or duplicate dispatch; 7-day measured soak and zero crashes/ANRs for enabled scope.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-25 — Cross-business pilot and proof of concept (P1)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-02, BP-09, BP-13, BP-16, BP-20, BP-21, BP-22, BP-23, BP-24.

Work: Run gated pilots with diverse consenting businesses using PILOT_PLAYBOOK.md. Start only certified scope; collect independently checked outcomes and business value, incidents and human effort.

Acceptance: At least five archetypes with separate pilot datasets and three independent businesses completing enabled-scope soak; staged lane expansion; owner acceptance; no synthetic success or retroactive exclusions.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.

## BP-26 — Continuous improvement and claim certification (P1)

Status: IN_PROGRESS. Owner: UNASSIGNED. Dependencies: BP-25.

Work: Weekly incident/root-cause triage, retained regression fixtures, fixed-build canary and comparable holdout checks. Publish scoped certificates, minimum samples, intervals and honest evidence limitations; update already shared promises.

Acceptance: Reproducible before/after reports, regression evidence and signed scope decision; no improvement claim from changed business mix, missing data or tiny samples; unsafe capability auto-pauses pending owner release.

Evidence required: implementation/source identity; test commands and pass/fail counts; negative cases; artifact/device identity where applicable; observation window; pilot measurements; independent reviewer and date. Attach evidence links in tasks.json.


## BP-27 — Installed app discovery and posting destinations (P1)

Status: IN_PROGRESS. Owner: UNASSIGNED. Dependencies: BP-03, BP-05.

Work: Discover supported installed social/business apps through Android package visibility and approved connectors. Distinguish installed app, signed-in identity, supported account/page type, permissions, available format and verified posting readiness. Show an owner-reviewed destination checklist during setup and after app/account changes. Do not auto-enable or post to every installed app.

Acceptance: Installed/missing/disabled/logged-out/multiple-account cases tested; correct LinkedIn member/company destination verified; unavailable routes explain why; fresh identity and permission recheck before each action; unsupported apps never appear as ready.

Evidence required: exact source/build/device and platform identity; tests and negative cases; owner-reviewed drafts; authorized native/platform proof; pilot metrics and reviewer sign-off.

## BP-28 — Channel-specific marketing intelligence with Groq (P1)

Status: IN_PROGRESS. Owner: UNASSIGNED. Dependencies: BP-04, BP-08, BP-09, BP-27.

Work: Use scoped approved business facts, brand voice, campaign goal and audience to create structured Groq briefs and channel-native drafts. LinkedIn content must address professional buyers with appropriate business value, factual evidence, useful insight and a clear next step; do not simply reuse TikTok captions, hashtags or video scripts. Validate model output against authoritative facts before approval.

Acceptance: Same offering produces meaningfully different owner-reviewed LinkedIn, Instagram, TikTok and YouTube drafts; fluent review where enabled; no fabricated testimonials, statistics, ROI or professional claims; prompt injection, stale knowledge, model failure and accidental cross-business facts blocked; measured draft acceptance and edit burden.

Evidence required: exact source/build/device and platform identity; tests and negative cases; owner-reviewed drafts; authorized native/platform proof; pilot metrics and reviewer sign-off.

## BP-29 — LinkedIn paid campaign workflow and spend controls (P1)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-05, BP-06, BP-12, BP-21, BP-22, BP-28.

Work: Treat paid advertising as a separate capability from organic LinkedIn publishing. Implement supported ad account/page binding, campaign objective, audience targeting, placement/format, landing page, creative variants, budget/currency/dates and conversion measurement. Groq can draft and recommend; explicit owner approval binds the exact campaign and spend limits. Use only an authorized supported LinkedIn mechanism; if permission is unavailable offer drafts and human handoff.

Acceptance: Current official integration and platform requirements documented at implementation; owner-approved test account/campaign validation; zero unauthorized launch, budget increase, billing/payment interaction or targeting changes; server/device limit enforcement and cross-device coordination; paused/finished campaigns verified; lead-form consent, tracking consent, factual claims and landing-page checks; spend/leads/conversions reports reconcile with platform observations.

Evidence required: exact source/build/device and platform identity; tests and negative cases; owner-reviewed drafts; authorized native/platform proof; pilot metrics and reviewer sign-off.

## BP-30 — Employee task contracts and scope certification (P0)

Status: IN_PROGRESS. Owner: UNASSIGNED. Dependencies: BP-02, BP-04, BP-05, BP-21.

Work: Define each employee job as a versioned task contract: goal, inputs, business facts, permissions, approved apps/accounts, deadline/contact hours, procedure, verification evidence, uncertainty handling, owner escalation and cancellation. Bound free-form requests to certified contracts; unsupported requests become drafts or handoffs.

Acceptance: Marketing, sales and relationship contracts span complete journeys; multi-step failures preserve progress and immutable effects; no arbitrary app operation or success claim outside certified scope; scoped readiness sheet distinguishes implementation, live proof and autonomy level.

Evidence required: versioned task/learning contract; source/artifact/device identity; negative tests and independent outcome review; scoped cohort and original receipts; reviewer/change authority and rollback result.

## BP-31 — Reliable execution and safe recovery across phone apps (P0)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-01, BP-06, BP-24, BP-27, BP-30.

Work: Harden observe-plan-act-verify execution against app/UI drift, account switches, expired login, missing permissions, uploads, timeouts and process death. Use bounded recovery and persistent workflow state; escalate unknown surfaces. Preserve SideEffectRunner and existing grace/approval semantics.

Acceptance: Observed fixtures plus cold-start, restart, UI-change and interrupted multi-step tests; no blind taps, duplicate dispatch or false completion; account/recipient binding and stop controls remain effective after recovery; certify supported app versions.

Evidence required: versioned task/learning contract; source/artifact/device identity; negative tests and independent outcome review; scoped cohort and original receipts; reviewer/change authority and rollback result.

## BP-32 — 24-hour availability and external supervision (P0)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-21, BP-22, BP-24, BP-30.

Work: Define operation windows separately from customer outreach hours. Add external heartbeat-gap detection, stalled-job alerts, charging/network/storage monitoring, durable queues, incident rota, account ownership lease and controlled takeover. Quantify single-device limitations and redundancy needs.

Acceptance: Seven-day per-device and then thirty-day scoped soak; externally detected process/phone/network failures; measurable detection and recovery times, no heartbeat equals UNKNOWN not healthy; takeover fences old owner and reconciles possible dispatch before replacement; quiet hours and staffing respected.

Evidence required: versioned task/learning contract; source/artifact/device identity; negative tests and independent outcome review; scoped cohort and original receipts; reviewer/change authority and rollback result.

## BP-33 — Complete business journey acceptance (P0)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-15, BP-16, BP-17, BP-18, BP-20, BP-30, BP-31.

Work: Prove inquiry to qualification to quote to acknowledged handoff to authoritative booking/order to reminder and consented feedback for each selected business archetype. Assign stage ownership and trace every business/customer event.

Acceptance: Natural consenting pilot journeys with negative/cancellation/owner-takeover cases; correct facts and real human acceptance; no dropped leads, invented quotes/bookings, duplicate messages or inflated conversion counts; incomplete journeys remain visible.

Evidence required: versioned task/learning contract; source/artifact/device identity; negative tests and independent outcome review; scoped cohort and original receipts; reviewer/change authority and rollback result.

## BP-34 — Learning intake and trustworthy operational outcomes (P0)

Status: IN_PROGRESS. Owner: engineering agent; independent reviewer UNASSIGNED. Dependencies: BP-04, BP-21, BP-22, BP-30. Evidence: `evidence/bp34/`.

Work: Audit existing LearningLoop, RecoveryExperience, LearningStore, selector outcomes and guidance consumers. Create one scoped learning intake from observed successes, failures, near misses, owner corrections, reply reviews, incidents and pilot outcomes. Reconcile heuristic success flags with canonical receipts and independently reviewed correctness.

Acceptance: Verified/uncertain/failed/blocked outcomes mapped without promoting guesses; coverage and lineage measured; poisoned customer text cannot become instruction; conflicting owner correction handled; business/account/language/build scope, consent and retention enforced.

Evidence required: versioned task/learning contract; source/artifact/device identity; negative tests and independent outcome review; scoped cohort and original receipts; reviewer/change authority and rollback result.

## BP-35 — Evidence-backed diagnosis and improvement proposals (P0)

Status: IN_PROGRESS. Owner: UNASSIGNED. Dependencies: BP-26, BP-34.

Work: Detect recurring failures and root-cause candidates, then use Groq to propose structured improvements grounded in evidence. Include target metric, examples, alternative causes, expected benefit, risk, affected contracts and rollback. Separate a hypothesis from accepted knowledge.

Acceptance: Held-out labelled incidents test diagnosis correctness and harmful suggestions; correlated cases deduplicated; no invented evidence or certainty; draft changes cannot weaken permissions, safety, policy pauses or replay protection; false learning alerts and provider failure recorded.

Evidence required: versioned task/learning contract; source/artifact/device identity; negative tests and independent outcome review; scoped cohort and original receipts; reviewer/change authority and rollback result.

## BP-36 — Learning evaluation, canary promotion and rollback (P0)

Status: IN_PROGRESS. Owner: UNASSIGNED. Dependencies: BP-06, BP-21, BP-22, BP-31, BP-35.

Work: Version learned rules/prompts/procedures; evaluate offline against fixed unseen regression cases, shadow without effects, canary approved scope, compare matched cohorts and promote only after explicit change authority and thresholds. Implement kill switch, quarantine and rollback.

Acceptance: No training/evaluation leakage; unsafe candidate rejected even with higher engagement; regression reverts before expansion; exact candidate/version/evidence linked to every action; rollback survives restart without losing receipts, business facts, denylist or approvals; no model edits production code/APKs.

Evidence required: versioned task/learning contract; source/artifact/device identity; negative tests and independent outcome review; scoped cohort and original receipts; reviewer/change authority and rollback result.

## BP-37 — Useful lasting memory and correction learning (P1)

Status: IN_PROGRESS. Owner: UNASSIGNED. Dependencies: BP-04, BP-09, BP-34, BP-36.

Work: Separate factual memory, approved procedures and probabilistic patterns. Retain owner corrections with provenance; expire stale patterns, retrieve scoped relevant lessons quickly and avoid repeating known mistakes. Distinguish a new offering fact from an operational strategy.

Acceptance: Correction applies on next eligible task with cited authority; stale price and revoked preference cannot reappear from backup/cache; multilingual corrections and conflicting sources tested; scoped lookup latency, correction retention, recurrence and unnecessary suppression measured.

Evidence required: versioned task/learning contract; source/artifact/device identity; negative tests and independent outcome review; scoped cohort and original receipts; reviewer/change authority and rollback result.

## BP-38 — Measured learning progress and owner learning dashboard (P1)

Status: NOT_STARTED. Owner: UNASSIGNED. Dependencies: BP-20, BP-21, BP-25, BP-36, BP-37.

Work: Show what Amara learned, why, approval/state, observed effect, regressions and rollback in plain language. Publish weekly same-scope learning reports and scoped readiness certificates; distinguish algorithm adaptation from model training.

Acceptance: Owner can inspect and revoke learned changes; no unproven self-improvement claim; comparable before/after cohorts and confidence intervals; retained control/holdout checks; recurring mistakes, correction uptake, safe promotion and human effort tracked; improvement can be zero or negative.

Evidence required: versioned task/learning contract; source/artifact/device identity; negative tests and independent outcome review; scoped cohort and original receipts; reviewer/change authority and rollback result.
