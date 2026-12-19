# Amara reliability mission
19 December 2026  /  TPS450M and OPPO CPH1933  /  East Africa Time

**Start with WhatsApp session detection, delivery proof and the render path.** In parallel, establish why each scheduled opportunity ran or stopped. Keep distribution supervised and preserve the current chat setting. The owner can restore OPPO separately while engineering proceeds offline.

## 01 / What success looks like
The goal is to deliver each permitted item once to its intended destination, prove the result and explain every missed opportunity. Both devices can have a healthy process while entire channels are failing.

| Last state in the 48-hour audit | TPS | OPPO | Both |
| --- | --- | --- | --- |
| Verified | 52 | 21 | 73 |
| Uncertain | 58 | 27 | 85 |
| Verification pending | 1 | 0 | 1 |
| Failed | 41 | 19 | 60 |
| All distinct actions | 152 | 67 | 219 |

**Where to start.** Group Status accounts for 42 uncertain actions. TikTok Stories account for another 23. Together they explain 65 of 86 unresolved outcomes. One of 71 Group Status attempts verified. Across both phones, 43 reached accepted Send and only one produced sufficient proof. The other 28 stopped earlier. Those are two separate engineering problems.

**Protect what works.** TikTok feed posts supplied 41 confirmations, Instagram 18, WhatsApp group chat 13 and Group Status one. Preserve these paths while fixing verification. Fifty TikTok image errors happened during preparation, before a delivery record. Adding them to the 219 would mix two different measures.

### The owner’s decisions
- Relink regular WhatsApp on OPPO using the intended account and normal consent. Confirm the account and assigned destinations before considering new work. Leave WhatsApp Business alone.
- Keep customer replies paused under the 13 December distribution plan. A later chat pilot needs a separate owner decision. Confirm which OPPO pauses were intentional and check TPS charging overnight.
- Review My Status sharing destinations, admin-only groups, YouTube restrictions and any outstanding order approvals separately. Until resolved, keep each affected action held.

### What the mission can promise
Engineering can stop mistaken retries, detect lost access, improve preparation and recover valid evidence. It cannot restore a revoked session, manufacture missing proof or guarantee access to another app. Each limitation gets a named owner and a visible status. This document proposes work. It authorizes no live sends or changes to settings.

## 02 / How the team will work
One lead integrates the release. Run python3 check_plan.py to check the handoff offline. The review-only.csv file must never feed a dispatch queue. Up to three implementers work concurrently in separate canonical worktrees. Run the independent reviewer in a freed slot. Each ticket in tickets.csv has one accountable role, a starting point in the code and a test that can disprove the fix.

### Before anyone edits the app
Use /var/www/cards.sanaa.ug/amara-canonical and its current instructions. The Sanaa-Agent workspace declares build 250 and holds existing work. Do not copy it over the release source. Recheck HEAD, branches, dirty files, device versions and the latest validated manifest. Record the common base and protect newer changes.

Both audited APKs match 544 at 5633292a00a0. The branch codex/amara-outreach-545 at df49326 contains six later commits but still declares 544. Compare its split-pane search, viewer bounds, rendered price checks, keyboard handling and rotation changes with the same fixtures on the installed revision. Record adopt, revise or defer per change and why. Preserve dependencies. A branch name proves no deployment.

| Wave | Engineer A | Engineer B | Engineer C |
| --- | --- | --- | --- |
| 0 · Reproduce | A1 session and access | B1 receipts and replay | C1 media reproduction |
| 1 · Repair | A2–A4 uptime and intake | B2–B4 WhatsApp | C2–C4 rendering and TikTok |
| 2 · Complete | A5 service health | B5–B6 chat and holds | C5–C6 remaining channels |
| 3 · Challenge | Test C’s failure cases | Test A’s recovery | Test B’s false positives |

The lead owns L1–L4 throughout. Follow the ticket dependencies inside each wave. A3 precedes B2. C3 and B1 precede C4. Wave 0 produces failing fixtures, a baseline comparison and agreed event fields. Wave 1 starts after the lead accepts those inputs. Wave 2 can proceed per dependency. Wave 3 uses the merged candidate, with a reviewer who did not author each change. No agent independently versions, signs, installs or drives a phone.

### Keep parallel work safe
The lead alone integrates changes to AccessibilityActions, WorkExecutor, AgentRuntime, AmaraWorkLoop, shared storage schemas and build files. Engineers return isolated policy or reader changes, test fixtures and a small integration diff for those files. Agree interfaces first. Merge evidence and identity handling before channel adapters. Serialize physical checks per device.

**For handoff, submit** ticket ID, base and patch commits, reproduced symptom, competing explanation, failing and passing test names, negative case, changed files, migration impact, before/after counts, remaining risk and evidence path. Missing evidence stays open. Do not merge unrelated Studio changes for convenience.

## 03 / Keep both phones available
### A1 · Detect the right account and session
At 21:55 on OPPO the companion logout screen appeared during group search. Amara reported a missing control. Its last verified group post had already been at 15:54 the previous day. Restoring access alone leaves the earlier failures unexplained.

- Observe the foreground package, activity and visible controls before search and again before dispatch. Distinguish signed out, account unknown, owner takeover, loading and ready. Never navigate through registration or use a cached identity as permission.
- Stop only the affected scope. Show one local incident per episode through the existing approved health path. Require a fresh matching account, shop and destination after relink. If account evidence is unavailable, show exactly what the owner must verify.
- Test ordinary WhatsApp and Business installed together, stale windows, an account swap mid-job and a genuine unavailable search field. No recovery may change packages, audience or credentials.

### A2–A3 · Explain every interruption
TPS reached 0% at 00:23 and resumed evaluation at 12:39. OPPO recorded three app pauses totaling 23 hours 11 minutes. Treat owner pause, power loss, stale heartbeat, background restriction and loss of connectivity separately.

- Build a timeline from OwnerPower, battery, boot, process, service binding, work progress, outbox acknowledgements and server receipt times. A dead phone cannot report itself. Where telemetry is already authorized, detect missed heartbeats from the observing side. Otherwise surface the monitoring gap locally.
- Proposed alert rule for an expected five-minute heartbeat is three consecutive missed intervals. Exclude known owner holds and maintenance. Mark the cause unknown until corroborated. Detect falling charge while plugged in. Deduplicate alerts, record recovery and never override a pause or the battery hold.
- Check fresh Terminal identity before work. Observe recovery across idle, app launch failure, DNS loss, expired sessions and a shop switch. Bound retries within existing limits. Preserve original claims, quotas and old-shop history. No catch-up burst after restart.

### A4–A5 · Make health actionable
Separate network reachability, authenticated catalogue access and media availability. The HEAD probe returning 404 proves only host contact. Check listener binding, notification visibility and overlay preference independently. OPPO worked without its overlay. Restore it only through the supported, consented path when expected.

Measure startup, health-check duration, CPU, charge trend, log growth and work delay under matched workloads. Exercise locked screen, reboot, notification storms and no active Promote campaign. Prefer bounded reads and deferred diagnostics. Report a missed work deadline even when heartbeat is green.

## 04 / Repair WhatsApp at each stage
### B1 · Protect the 86 unresolved actions first
Build an immutable review list from the 85 uncertain and one pending outcomes. Resolve identifiers against original local records. The CSV prefixes are references only. Compare exact account, shop, target, content and time with existing evidence. Record matching, conflicting, expired or unavailable evidence separately. A late sent marker alone changes nothing.

Preserve the transaction sequence and duplicate locks. ACTING, VERIFICATION_PENDING, UNCERTAIN and VERIFIED cannot trigger an automatic repeat. Test process death before and after the external tap, restart, midnight rollover and archive recovery. Keep the 12:59 TPS pending case and 13:04 skip as a regression. No synthetic repair of history.

### B2 · Separate eligibility from preparation
Check enrollment, fresh shop, exact subgroup, admin access, Add group status, cadence, audience and available original before expensive work. TPS recorded 20 missing-control skips among work results. Do not add these to the 28 failed delivery attempts. Distinguish unsupported group, delayed load and missing permission. Keep the configured interval, the existing rolling cap of ten per group and four-failure preparation hold. Possible sends still consume capacity.

### B3 · Recover proof after a single action
TPS had 20 checks still in the editor, seven missing owner evidence, two wrong times and one missing artwork match. OPPO had eight without the viewer, two missing owner evidence, one editor and one artwork miss. Preserve OPPO’s positive case.

- Trace editor exit, foreground, group pane, viewer, owner, upload completion, time and artwork. Compare the candidate branch with build 544. Exercise delayed views and recycled nodes within the existing deadline. Verify the scene again after any text recognition.
- Require the complete existing proof for the precise action. Reject an old slide, another group, a draft, matching price alone, wrong owner, stale time or changed artwork. A timeout after a possible Send remains unresolved. Further observations are read-only.

### B4 · Keep group chat and My Status separate
Classify all 16 TPS and five OPPO held group schedules. Distinguish ambiguous names, restricted posting, missing images, unverified composers and prior dispatch. Verify the exact outgoing photo, full caption and marker together. Never choose the closest group name. My Status has its own owner, caption, time and WhatsApp-only audience requirements. Test the four extra-destination blocks and one unconfirmed selection. Never remove a destination automatically.

## 05 / Fix rendering and social delivery
### C1–C2 · Follow the asset through the final render
All 50 TikTok HTTP 404 work results reached render start. All 16 affected service listings later verified on the same phone. The original URLs and gallery slots are unknown. Treat a disagreement between preliminary checks and final selection as a hypothesis. Include the five WhatsApp media failures as a separate sample.

- Begin with OPPO services 215, 175, 17 and 130 and TPS service 48. Compare template, motion version, exact required slot order, asset fingerprint, preflight result, cache age and final response using synthetic or approved redacted inputs.
- Derive one media plan for preflight and rendering. Test a valid primary with a missing second image, different crop order, expired URL, stale cache, changed bytes, low resolution and transient network loss. Reuse verified bytes only when their identity and binding still match.
- Exclude a known-bad candidate before binding when existing rules allow. Preserve pinned content and exact order. No cross-listing substitution. No automatic retry of a possible send. A fresh successful selection must not be poisoned by an earlier 404.

### C3 · Preserve feed publishing and drafts
TPS recorded 76 identity failures on 27 work keys before the 19th. Of 814 navigation holds, 727 showed an unfocused comment hint. Test this layout against a typed draft, focused keyboard, hidden handle, two windows, wrong account and owner takeover. Accept navigation only with positive public-feed evidence. A resource ID alone proves nothing. Preserve the recent working TPS path and OPPO’s recovery.

### C4 · Stories and public comments
For 23 uncertain Stories, isolate ring, viewer, matching artwork and fresh time on the expected account. Test an older slide first, delayed upload, missing ring and stale archive. Stop at an unproven receipt. For 18 failed comments and one uncertain comment, trace search, post identity, comment reader, keyboard, author, staged text and posted row. Never interact with an ambiguous editor or repeat a comment. Keep community discovery distinct from replies.

### C5–C6 · Instagram and YouTube
Protect the 18 verified TPS Instagram results while testing seven uncertainties. Test photo and Reel separately through upload, exact account, caption and media proof. Preserve OPPO’s existing configuration and report Lite support separately. Keep restricted YouTube uploads parked. Verify owner review, channel, permissions, audience, shared allowance and existing evidence before eligibility. No test uploads.

## 06 / Make failures visible and prevent repeats
### B5–B6 · Customer work and business permissions
Automatic WhatsApp replies were paused on both phones. The 19 TPS and 293 OPPO direct observations can include repeats. They do not establish how many customers needed help. There were 3,165 unreadable notices on TPS and 581 on OPPO. Verify grouped summaries, transport notices, unknown timestamps and the same notification changing over time.

- Show both reply switches and the effective decision. With chat off, permit only authorized observation. Deduplicate repeated notices without losing a real second message. Keep unreadable events separate from customer work.
- Exercise enabled replies offline with synthetic conversations. Require fresh shop, contact and thread evidence, message freshness, owner takeover, opt-out and review handling. Never release a backlog on enablement. Keep the two uncertain owner alerts separate from customer replies.
- Verify that a disabled channel, approval-only order or rate-limited provider has an actionable reason. Preserve the five order escalations per phone without assuming ten distinct orders. Keep approvals with the owner. Never generate extra outbound traffic to verify a fix.

### L2 · Count opportunities before work starts
Record one scheduled opportunity per device, shop, channel, account, destination and original slot. Associate every attempt, transaction and observation with it. Use opaque scoped identifiers. Keep raw contact data, captions, signed URLs, credentials and screen images out of shared reports.

| Measure | Rule for the daily report |
| --- | --- |
| Scheduled coverage | Reconcile every due slot to eligible, explicitly excluded or unknown. Show hours paused, offline and unobserved separately. |
| Verified delivery | Unique verified eligible slots divided by eligible slots. Keep technical failures, unknown dispatch and missed due work in the denominator when eligible. |
| Proof quality | Report accepted sends, verified receipts, unresolved age and disputed matches. Count delays separately from preparation failures. |
| Lost work | Show jobs blocked before dispatch, repeated attempts per key, oldest open item, expired evidence and reason by device and app version. |

Freeze eligibility from policy and assignment at the due time. Never exclude an outage, failed render or missing permission retroactively to improve a rate. Reconstruct due work from the last approved schedule during outages where possible. If the denominator cannot be established, report unknown and withhold a pass.

### Keep data trustworthy
Join local ledger, queue, evaluation journal and authorized backend acknowledgements. Separate new issues from historical review counts of 732 and 1,150. Each device added two review items in the window. Check consistent SQLite snapshots, truncated lines, repeated events, delayed outbox delivery, clock skew and schema changes. A failed copy requires a clean reread before diagnosing corruption.

## 07 / Release and prove the result
### L3 · Challenge the integrated build
Run without external dispatch using synthetic screens, a fake clock and simulated receipts. Every affected path needs a positive fixture and a near-match that must be refused. Exercise kill and restart at every transaction boundary, concurrent workers, competing phones, stale schedules, shop switch, offline recovery, app updates, low storage and midnight in Kampala. Reject any duplicate, lost lock, cross-shop leak, silent audience change or false receipt.

Test long titles, explicit breaks and unbroken words across templates, channels, aspect ratios, posters, animated frames, previews and exports on both phones. Measure actual width, use real 900 or 800 weight, at most two lines, preserve essential terms and full catalogue data, and reject clipping, overlap and invented claims.

### L4 · One supervised release at a time
1. Merge reviewed changes in canonical Git. Keep private data outside Git. Choose an increasing version above both phones and concurrent releases. Run scripts/release/validate.sh on a clean committed VPS checkout. Verify Android debug and release, Flutter, native, backend, learning, redaction and posting boundaries. Compare test identities, skips and coverage against 544. Its archived Android baseline passed 3,524 per variant.
2. Record commit, tree, locks, toolchain, APK, DEX, ABI and signing certificate. Check the trusted registered phone identity, package, signer continuity, installed version and hash, idle state and settings snapshot. Install only the exact validated signed APK in place on TPS first under standing approval for completed development releases.
3. Compare installed bytes, retained settings, holds, scopes and quotas. Verify process, foreground service, accessibility binding, notification listener and visible notifications, expected overlay, fresh heartbeat, work progress and no new crash. Check that normal owner pause is respected. Proceed to OPPO only after TPS passes. Repeat every check and report each device separately.
4. If unavailable, retry later. If a check fails, stop rollout, protect evidence, use existing authorized safety controls and prepare a higher-version corrective release. No downgrade, uninstall, data wipe, forced permission or partial install. No new posts, audience changes or replays for testing.

### Observe existing authorized work only
Compare at 2 hours, 24 hours, 48 hours and seven consecutive supervised days after each phone’s install. At two hours verify liveness and safety. At 24 hours check overnight power and recovery. At 48 hours rerun the audit with the same definitions. At seven days review by device, channel and destination. Use FIELD-REVIEW.md and scorecard.csv for definitions and stop conditions. Extend sparse samples. A verified installation and proven channel reliability are separate decisions.

## 08 / Would full implementation solve it?
**My assessment is conditional.** Implementing every ticket should address the observed software failure paths. A passing build alone would leave major risks. The mission only earns a reliability claim after the following challenges are answered with evidence.

| How a team could appear successful | Evidence required to prevent it |
| --- | --- |
| Suppress difficult work and report fewer errors | Compare planned, eligible, unknown and verified slots. Reconcile all 219 historical actions and every new due slot. Flag any unexplained fall in coverage. |
| Loosen proof to turn unknowns green | Independent review of positive and near-match fixtures. Review disputed receipts and a sample of new matches. Any false confirmation blocks acceptance. |
| Fix OPPO by relinking and declare victory | Show the pre-logout search, media, permission and viewer failures separately. Verify a fresh intended account. No other app may substitute. |
| Pass on one phone or only for one day | Keep separate device and app-version results. Repeat across overnight idle, restart, day rollover and delayed views. Reopen on app drift. |
| Show a heartbeat while the scheduler stalls | Compare work progress, latest verified receipt and oldest eligible slot alongside heartbeat. Deduplicate alerts while retaining duration. |
| Gain delivery by losing safeguards | Simulate owner takeover, account drift, duplicate workers, archive expiry and held receipts. Any unauthorized action is a stop condition. |

### Proposed acceptance criteria
Carry forward the 13 December targets of at least 99% verified eligible feed and group advertising slots and 98% for Stories and Status. Apply them separately per phone and enabled channel. Proposed minimum samples are 100 and 50 eligible slots respectively across at least seven supervised days. These are operational thresholds. They do not guarantee future performance. Never increase cadence to gather evidence.

Require zero duplicates, unauthorized actions, wrong accounts, wrong recipients, false receipts and lost uncertainty locks. Require every eligibility decision to be explained. Record owner-held, externally blocked and insufficient-evidence channels separately. Do not claim a channel passed on zero work. For enabled comments, require verified author, post and body for every claimed success and independent relevance review before wider use.

### When the same issue returns
Reopen the original ticket on the first repeated confirmed defect. Preserve a redacted failing trace, compare last good and first bad versions, add it to the permanent test suite and rerun both device profiles. An owner hold stays visible until the owner resolves it. An expired receipt may remain unknown forever. Record a per-device decision of proven, regressed, blocked or insufficient evidence, with the next responsible person and check date.
