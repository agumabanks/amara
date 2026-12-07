# Promote: reliable boosts and clear results

The three-hour OPPO pilot finished with **2/6 verified publications (33.33%; 3.3/10 for planned delivery)**. The slot ledger matches the original verified TikTok transactions. The two opportunities on build 438 produced 1/2 verified results. Build 439 was installed after the pilot to correct the newly discovered rotation conflict. A complete six-slot trial wholly on build 439 remains the next acceptance test.

The selected catalogue item was **Thermal Mini Printer**, UGX 160,000, SKU 2682. This was an organic TikTok campaign on the owner's existing business account. Its scheduled window was 6 December 2026 19:50:17–22:50:17 UTC, or 22:50–01:50 in Uganda across 6–7 December. Actual activation was 19:53:15 UTC. The original window, ad count and receipt history were preserved throughout the update.

| Ad | Due UTC | Recorded result | Build during window |
| --- | --- | --- | --- |
| 1 | 19:50 | Held | 434 |
| 2 | 20:20 | Verified | 434 |
| 3 | 20:50 | Missed | 434 |
| 4 | 21:20 | Missed | 434 |
| 5 | 21:50 | Verified | 438 |
| 6 | 22:20 | Missed | 438 |

The first ad was held by the account's minimum posting interval. Routine ads consumed that interval before the next two unsuccessful windows. Build 438 makes new routine TikTok ads yield around an active, owned boost slot. Original transactions retain their verification and recovery paths. The live backend recorded the new `owner_boost_active` deferral code. That first correction missed a rotation interaction: the deferral consumed a shared 38-minute TikTok turn ending at 22:38 UTC, beyond the final slot’s 22:35:17 deadline. Build 439 gives explicit boosts their own schedule and prevents proved routine preparation waits from consuming a turn or being retired as failed occurrences. The original slot history remains unchanged. The build 438 owner pause and installation occurred between expired and future campaign windows; the account limits and destination permissions were preserved.

The pilot had 1 held, 3 missed, 0 failed and 0 uncertain slots. Native campaign state at final observation: **COMPLETED**. Reach, enquiries, sales and return on spend remain **unmeasured**. Profile-wide follower or like changes are outside this campaign's attribution evidence.

The installed build 439 includes iOS-style Promote and Settings groups, product cards, Cupertino controls, short errors, paused-group exclusion, duplicate-draft protection, and a durable preparation claim that preserves late original verification. On the OPPO, the Settings activity summary timed out and displayed “Activity details unavailable”; the power control remained usable. Reducing this read latency remains mission work. Accepted campaign outcomes write structured, deduplicated JSON logs. The console leads with verified progress, keeps raw receipt details available, and distinguishes settled slots from unresolved delivery evidence. Its delivery summary requires complete, consistent integer counters. The console retains the last received snapshot. Its final missed slot remains pending in that stale server snapshot because this client reports work outcomes rather than explicit expiration observations. The final direct phone audit supplies the completed six-slot result. Formal campaign lifecycle telemetry is the first follow-up priority.

| Validation | Result |
| --- | --- |
| Android Debug | 3,119 passed; zero failures, errors or skips |
| Android Release | 3,119 passed; zero failures, errors or skips |
| Flutter | 191 passed; analysis clean |
| Related Laravel tests | 67 passed / 443 assertions |
| Staged publication / learning backend | 23 / 4 passed |
| Offline learning checks | 26 passed |
| Native C++ | 5 regression groups passed under address/undefined sanitizers |
| Side-effect boundary | Clean across 517 Kotlin files |
| Evidence redaction | Positive and negative fixtures passed |

Installed build: **439 / 0.10.421**. APK source commit: `2325300b63070500ce9c3f2f242a394161f9cab6`. Installed SHA-256: `f1a4ceedb422e4f08515754610776183b2789acda112b2262a4955de50a8dbb6`. The installed bytes match the tested artifact and the prior signing certificate. Canonical commits `9729cd1` and `6f25e44` retain the later console presentation patch; the APK source includes those source records.

Full release evidence is retained at `/var/www/cards.sanaa.ug/amara-boost-20261206.Lx2fpg/release-439`. Private phone receipts, monitor samples, original-transaction checks, installation evidence and server correlation remain at `/var/www/cards.sanaa.ug/amara-boost-20261206.Lx2fpg`. The monitor recorded 185 samples and 20 phone-capture errors; unavailable samples were kept as errors. Final scoring uses the durable receipts. Campaign outcome upload delays observed during the run are recorded separately in `upload-latencies.json`.

The next mission targets a demonstrable 10/10 delivery experience:

1. Run a fresh six-slot campaign wholly on the fixed build, with six exact-target verified receipts, and exercise pause, connectivity loss and verification recovery while retaining each original transaction.
2. Show the next eligible ad time and remaining capacity across active boosts before activation. A quick boost's duration starts at first activation; explicit schedules and pause/resume retain their dates.
3. Send current campaign lifecycle observations and expose sync freshness. Keep counter consistency, signed shop binding, event identity and deduplication through retries. Measure normal connected upload latency against a 60-second target.
4. Keep product identity available during catalogue refresh and measure cold-load latency on the OPPO. Test large text, error recovery and paused destinations on the complete owner flow.
5. Measure attributed enquiries and completed orders separately from publication. Preserve explicit unknown attribution and refund reconciliation. Reconcile any expired preparation against its original work and receipt before assigning a terminal result.

Acceptance is evidence based; the pilot's 3.3/10 measures planned publication delivery only. It is not a score for all Amara modules or commercial return. A 10/10 delivery claim requires all six planned slots verified on their intended destination within the agreed window, no duplicate posts, no unresolved transaction, and matching phone/server terminal counters. Automated tests alone cannot establish that field result.

| Follow-up | Completion evidence |
| --- | --- |
| Scheduler reliability | Six-slot run entirely on the corrected build; routine deferrals preserve their queue and do not spend a business turn; ordinary account limits still apply |
| Honest activation | Capacity preview and next eligible time agree with the actual scheduler; quick-boost end time derives from first activation; repeated Start cannot create duplicate work |
| Lifecycle and freshness | Start, pause, resume, expiration and completion reach the signed shop-bound read model; delayed and duplicate uploads converge to the same counters; stale/offline states stay visible |
| Owner controls and recovery | Pause prevents new dispatch; reconnect verifies an original in-flight publication before considering any future work; an uncertain receipt never causes a replay |
| Phone experience | OPPO cold-load timing recorded; large text and network failures remain usable; paused WhatsApp groups stay disabled; raw platform exceptions stay out of owner-facing text |
| Commercial measurement | Campaign-linked enquiries, completed orders and refunds use auditable identities; publication, reach and sales remain separate measures |

Implementation order: lifecycle/freshness, activation and capacity, then a complete device acceptance run. The rotation fix is implemented and installed; the remaining rows are planned work. Do not extend or replay this completed campaign. A new live trial is a separate bounded campaign, with its own start/end and receipts.


## Device recovery and delivery verification

The three-hour printer pilot verified 2 of 6 planned deliveries. One slot was held and three expired. The field score remains 3.3/10 until a fresh campaign finishes. Report each campaign separately and keep every planned slot in its denominator.

On the OPPO, verify that Phone access can lock an idle device, that scheduled work wakes the display, and that secure keyguard hands control back to the owner. Verify search by reading the current editor on both WhatsApp and TikTok. Record which app version needed a focus retry. In Cards, inspect the device trace after an offline interval and reconnect. A second device of the same seller and app version should receive the retry hint after three confirmed recoveries form a majority of recent attempts. Each phone must still verify its own editor.

For WhatsApp, request Check group on each paused, permitted group. Count a new post only after the group and its original receipt have been verified and a future scheduled send has its own receipt. For TikTok, measure discovery, comment entry and verified public comments separately. For Promote, run a new campaign within the owner's quiet hours, cadence and caps. Record planned and verified slots, all holds, misses and uncertain outcomes, and the time when Cards reflects the final totals.

## Paying-client acceptance run, December 7

The OPPO and Cards agreed on the finished printer pilot after the owner-facing Sync progress action. The verified delivery result was two of six. A separate six-slot printer campaign started on build 440 at 08:25 EAT and runs to 11:25 EAT. Keep its receipts separate. Compare each slot with its original transaction and the Cards snapshot. Track campaign delivery and attributable enquiries separately.

The seven-hour queue inspection found four pending read-only recovery jobs covering two group destinations. Repeated recovery requests changed the timestamp used in the job key. Preserve the first outstanding request across process restarts and check that another request becomes eligible after the first check resolves. Field acceptance requires one pending recovery per destination and a verified future scheduled delivery. The earlier completed WhatsApp and TikTok comment jobs had no corresponding verified group posts or comments in that interval.

For TikTok, record the first point where a run stops: incoming comment discovery, selection of an eligible comment, editor readback or verification of the original reply. For Settings, exercise Phone access from the ordinary tab and from search, including the busy-device response. Leave screen-control and reinstall tests until the three-hour trial ends so those tests do not alter its delivery rate.

### YouTube community replies

The existing YouTube implementation publishes Shorts and verifies their publication. The source audit found no YouTube comment-reply worker or confirmed reply receipts. Add this as a separate capability.

1. On a seller-owned video, establish the signed-in channel and the exact video and parent comment. Capture whether comments are available and whether the channel has already replied. Exercise disabled comments, switched channels and removed comments against synthetic fixtures.
2. Present an eligible parent comment and a draft in Work for owner review. Bind approval to the channel, video, parent and draft. A changed parent, changed channel or withdrawn approval invalidates that draft.
3. Submit an approved reply once. Verify the reply under its original parent after reopening the thread. Retain the original receipt on interruption and offer read-only reconciliation for ambiguous outcomes.
4. In Cards, distinguish eligible comments, approved drafts, attempted replies, verified replies and unresolved outcomes. Report reply reliability against approved eligible replies. Track enquiries and orders only when the corresponding business records establish attribution.

For paid-client acceptance, exercise two different supported phones, a lost connection, interrupted submission and duplicate discovery. Record verified replies, unresolved outcomes and duplicate publications. A Shorts upload or queue completion cannot serve as reply evidence.

### Account continuity during a boost

The second field run exposed a selected TikTok account change outside the campaign. The original account binding prevented the scheduler from sending the printer campaign to the other profile. An ordinary post on the other profile produced its own verified receipt. Prevent automatic profile-follow updates while the selected account belongs to an active boost on this phone and shop. The campaign card should name the required account if the selected account differs. Keep original receipts tied to their dispatch account.

A visible “Continue editing this post?” panel can cover the TikTok profile header while the Profile tab remains selected. Detect the observed panel and ask the owner to resolve it. Cards should record a coded draft blocker and search navigation blocker so an owner can distinguish them from publication uncertainty.
