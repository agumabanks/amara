# Direct OPPO journal findings, 17 November 2026

ADB reconnection succeeded. The read-only diagnostic worker finished successfully, exported the retained internal journals, and the three relevant files were pulled. Their **SHA-256 hashes match the phone** and every line parses as JSON. Raw files remain private under `/tmp/amara-oppo-review-20261117/device/recent/`.

The fixed comparison window remains **15 November 18:23:51–17 November 18:23:51 UTC**. It contains **27,130 direct journal events**, including **1,739 outcome events**. The export also contains a follow-up runtime snapshot around 18:30 UTC, explicitly outside that comparison window. [device-summary.json](device-summary.json) contains reproducible aggregate evidence; [analyze_device.py](analyze_device.py) validates the device hashes and reconstructs it.

## Findings that change the repair priorities

1. **Terminal identity/session reliability is a cross-feature blocker.** WhatsApp records **160 outcome events waiting for a verified Terminal shop**, plus **18 Terminal refresh failures**. These are repeated events, not 178 unique customers. Terminal recovery observed loading/branding 36 times, point-of-sale 55 times, an unclassified surface 33 times and a different app 29 times. A point-of-sale screen alone does not establish fresh signed shop proof.

   Android exit history independently records **DEPENDENCY DIED on 16 November at 13:32:21 EAT / 10:32:21 UTC**: Amara depended on `com.soko24.soko_seller_terminal/.AmaraBridgeProvider` while the provider process died. Canonical `TerminalShopIdentity.readFresh()` calls `ContentResolver.call()` and `read()` queries the provider. Investigate an appropriately scoped unstable provider client, bounded failures and recovery tests; preserve signed identity, expiry and shop isolation. The exit record does not establish why Terminal died.

   This is intermittent: a signed identity was observed again at **17 November 18:29:19 UTC**. Do not conclude that the owner is currently signed out or ask them to log in solely from old failures. The backend outbox itself requires a signed shop before enqueueing outcomes (`AgentEventOutbox.enqueueOutcome()`), so failures during lost shop identity can be missing from its mirror. Direct journals are essential for this investigation.

2. **TikTok Search navigation is the dominant profile-read hold.** Search-return checks recorded **281 `search_header_mismatch`, 42 `search_results_header_incomplete`, five `search_query_changed`, and 88 allowed checks**. Repeated profile holds predominantly include the current `hy0` Search input. Posting records **58 unreadable own-profile outcomes**, while community work records **29 unavailable-profile outcomes** and **17 unreadable search/post-navigation outcomes**.

   Source `TikTokSearchNavigation.holdReason()` binds the public Search controls by ancestry and geometry, including the top quarter of the captured frame. The captured reason establishes which guard failed; it does **not** establish whether keyboard resizing, a changed layout, cached nodes or another geometry difference caused it. A fresh native frame at a natural recurrence is needed before changing that check. Do not weaken selected-account proof to compensate for navigation failure.

   The uninstalled candidate 388 handles active photo controls and cached comment editors, but that alone cannot be claimed to fix the dominant Search-header failure.

3. **WhatsApp often reaches the correct header without proving the original incoming row.** There are **38 original-route navigation failures**. The route opened in all 38; **33 retained the exact header**, but the matching-message-row count was **zero in 36 and two in two**. Both missing and ambiguous message proof remain held. Separately, six outcomes report expired/unavailable original notification routes, five report a changed thread during preparation, and three report unavailable exact phone proof.

   Inspect message-row extraction, current scroll position, expansion and exact notification-to-row matching. Preserve original-message and exact-phone checks. Current WhatsApp is **2.26.44.90**, updated **17 November 04:22:59 EAT**; capture fixtures for this version, but do not assume that update caused failures that already occurred earlier.

4. **Some posting failures really are content preparation.** **14 TikTok posting outcomes** say no checked offering had both usable required photos and an acceptable headline. Distinguish this from the larger profile-navigation problem. Reject unusable candidates and inspect why headline/photo selection exhausts its bounded pool; do not invent catalogue facts or silently use a different pinned offering.

5. **Group skips have two different causes.** Six outcomes could not find a single exact group conversation; five explicitly held a prior possibly dispatched effect. Four additional outcomes report unverified broadcast legs. Fix exact group lookup from current evidence. Keep uncertain-delivery holds; a prior dispatch is not a selector failure and must not be replayed.

6. **Stories need delivery-verifier investigation.** All eight uncertain Story outcomes explicitly report that Story was tapped but fresh matching artwork was not observed on the selected account's own Story. Existing dispatch uncertainty is preserved. This is not evidence that all eight failed to publish. Review native proof and original dispatch timing without reposting; some Stories may already have expired.

## Consequences and current operating state

- Existing circuit breakers generated **143 WhatsApp reply, 13 TikTok comment and 13 TikTok post deferrals**. These are downstream pauses after repeated failures. Resetting them would not repair the underlying navigation/session failures.
- **98 session-budget deferrals were quiet-hours scheduling**. Two additional policy deferrals reached the three-external-action session limit. These are explicit controls, not unexplained stoppages.
- The follow-up queue snapshot contains **1,164 OWNER_CLOSED, 724 NEEDS_REVIEW and one PENDING** row. These totals include historical work; do not call them new two-day failures or unique unanswered customers. The single pending row was an inventory check. Historical review rows and uncertain receipts were not cleared.
- Amara was **owner ON, running, WAITING**, with a summary that it yielded to phone use. Foreground service, Accessibility service and notification listener were bound. The artwork publishing hold was **OFF**. YouTube and Instagram were **disabled** in settings, explaining their absence from current automated publishing evidence; neither was enabled by this review.
- There is **no current full-pool Groq rate limit** in the follow-up snapshot: three configured keys, zero rate-limited keys, zero retry delay, and observed HTTP 200 capacity records for headline/reply preparation. This corrects any inference from the backend's unreported default `groq_healthy=false` field. It does not guarantee future provider capacity.
- The phone's boot reason is **`reboot,shell`**, with uptime consistent with the previously inferred reboot. Do not label the large heartbeat gap an Amara crash. The provider-death exit is a separate, earlier recorded event. Older ANR/crash entries predate the requested window.
- Android currently reports **thermal status 3** and marks a captured background job **restricted due to thermal**. This can delay WorkManager even when Amara's own governor permits work. In the two-day journal, Amara's battery-based thermal samples are **4,296 NORMAL and 431 WARM**, with no HOT sample. Its source explicitly handles ColorOS aggregate/battery disagreement. Do not attribute two days of failures to overheating or disable Android's thermal protections.

## Concrete repair sequence

1. Isolate Terminal provider death from Amara and verify bounded shop-proof recovery under provider failure/restart.
2. Reproduce the observed TikTok `hy0` Search-header geometry failures with current native frames and focused behavioral fixtures; retain draft/account guards.
3. Fix WhatsApp original-row visibility/uniqueness against the current app version, including scroll/expansion and changed-thread cases.
4. Repair bounded creative selection and exact group navigation; keep original transaction and content bindings.
5. Improve Story/publication verification from original delivery evidence, with no blind retries.
6. Validate a clean canonical candidate, then observe actual eligible work and recovery. Check Android scheduling under thermal restriction separately from application policy.

This turn collected and studied evidence. **No application source/settings/receipts were changed, no update was installed, and no message or publication was triggered.** An optional native read was requested; Amara itself was foreground when queried. No third-party app was opened for inspection.
