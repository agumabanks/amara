# TikTok stall investigation — 30 September 2026

## Findings at 13:05–13:15 Africa/Kampala

Both phones connected: OPPO `192.168.1.65:40409`, TPS `192.168.1.66:5555`. Both installed 0.10.87/code100; Accessibility bound, no crashed service. This is a daytime stall, not the 23:00–06:00 quiet window.

Last locally VERIFIED `post_tiktok` receipts: OPPO 06:12:32, TPS 06:24:13. These receipts contain own-profile caption verification, but fresh publication time/URL was not independently re-established. User reports no posting for six hours. Do not claim new posting from old receipts.

Both daily TikTok plans paused after three failures. All six recorded failures say account/shop did not match the daily plan, with no dispatch. OPPO attempts 07:46, 09:00, 11:03; TPS 07:21, 07:52, 08:35. Later read-only native profile inspection identified the expected accounts: OPPO @sanaamedia, TPS @soko24.co. The old combined failure text cannot establish whether earlier failures were transient unreadable profiles or a real shop/account mismatch. Do not pretend that distinction is proven.

An additional discovery deadlock exists: fresh signed Terminal proof is required before proposing SCREEN work, but SCREEN execution is what can reopen Terminal when its background provider cannot refresh. Fix allows daily-mode proposals only using the previously owner-saved exact account/shop binding. Fresh signed scope wins when available; actual execution and irreversible dispatch still require fresh signed shop and live account identity. Fixed mode is unchanged. Changed shops cannot regenerate or reuse an old daily allowance.

## Candidate 0.10.88/code101

- Proposal-only bound account recovery in DailyPostingStore, AgentRuntime, ShortsWorkSource; cancellation propagates; invalid/cross-account bindings fail closed.
- DailyPostingIdentity distinguishes changed signed shop, invalid plan account, different observed account, and unreadable profile. Only unreadable identity gets one bounded retry. Different observed account never retried into acceptance.
- WorkExecutor checks identity before expensive rendering and again afterward; Terminal lease refreshed after profile inspection and after media preparation. Final schedule and warning/dispatch guards unchanged.
- DEBUG shell-only read-only TEST_DAILY_POSTING_IDENTITY_CHECK exercises fresh Terminal recovery plus the actual identity checker under exclusive device ownership. No publication or receipt mutation.
- Native event log shows a TPS broadcast ANR at13:09:20 from the read-only TEST_SOCIAL_SURFACE_READ calibration waiting behind live work. Both this check and the new identity diagnostic now have a45-second whole-diagnostic timeout, including waiting for exclusive device ownership; cancellation does not cancel the work holding the lock. This was diagnostic-induced, not evidence of an unattended-loop crash. Check service binding after install.
- Doctor now explicitly reports the selected daily account's rest-of-day pause and next-day continuation. Historical pauses and accounts no longer selected do not create current blockers; interval mode does not report a dormant daily pause. It does not reset the pause.
- New regression tests cover proposal binding, account/shop switching, corrupt binding, cancellation, transient profile recovery, bounded failure, wrong account, wrong shop, and invalid identity.

Build/run status is updated below after final compilation and installation. Preserve the daily plans, their paused state, back-off, missed slots, and all unknown receipts.

Final source build `/tmp/amara-build-101-installed.log` passed all1340 Android tests (zero failures/errors), debug assembly, and release Kotlin compilation. APK SHA256 `396fa64c069056b3ebfff5fa808257df5c807de0b1d15032ffd5303aa4663825`. Both installs succeeded: OPPO lastUpdate13:33:28, TPS13:33:36, package101/0.10.88 confirmed on both. Accessibility bound on both, no crashed service.

Actual new-build native identity checks PASSED: TPS13:35:21.998 and OPPO13:35:28.522 logged `ready=true`, empty blocker, `dispatch_started=false`. Checks exercised reopening/refreshing the signed Terminal shop plus live expected TikTok profile using the new bounded identity checker and the saved owner/shop binding. This is not a post verification, not rendering/upload proof, and not evidence the earlier failures could not recur under other UI states. No fresh TikTok publication is claimed.

Post-install plan/timestamp hashes still exactly match both originals. Both daily TikTok pauses remain intact. Temporary inspection holds released after identity checks. Normal eligible work can resume under owner/health/permission guards; TikTok daily posting remains paused for this day. Owner permission for supervised fresh interval-mode canaries is still unanswered. Do not silently switch modes or reset the pause.

Final exports at13:36 show both loops `running=true`, `SENSING`, with no inspection hold retained. TPS has no IN_FLIGHT row. OPPO retains a prior-process WA_REPLY_INBOUND lease (hashed key `bf17cc764f2cd05e50cc3fc14bbc59cb09ffe03a3a352f545eb3352eef457d79`); this is not proof of a sent reply. Leave its original receipt/lease guards intact, inspect any effect before a retry, and do not assume a retained lease means a currently executing thread. Native event inspection found no new ANR/crash after101 installation; the TPS13:09 diagnostic ANR is historical.

Before installation the immutable plan/timestamp hashes still match the prior live restart test: OPPO `315a87feca6fc9d8785e517ee52d50820ac15b0760c463e3c2a939a258bc507d`; TPS `2b227c2e580a6170617d6dfddff4fb532e986145ebf4b123c846f3b06b131a69`. Both have no in-flight work at the last inspection. Inspection holds were bounded300seconds; never leave them extended indefinitely.

Owner clarification requested: may each phone temporarily use interval mode for one supervised *fresh* test post, then return to its existing daily plan/pause? No response at this checkpoint. Do not override the three-failure rest-of-day pause silently.

## Other current blockers

OPPO YouTube has two import-verification failures, no upload dispatched. TPS queued sources can be absent from the recent own-profile posts scanned for export. Both share @soko24-co, so the separate-device allowance does not coordinate the channel's combined volume. Owner channel choice remains unanswered.

TikTok community read-only checks identified own profiles but feed captions were unreadable. Earlier TPS relevant-post decision was 0.7 below policy threshold0.8, so no comment was sent; do not lower relevance just to force a test comment.

Naalya E-Trade/Status recent unknown publication receipts must not be replayed. Missing manager number and commercial-policy timezone/allow-list decisions still prevent unattended-ready sign-off. Latest OPPO live WhatsApp reply failed exact conversation/incoming-message binding; it did not prove a new reply. Wait for any active reply attempt to finish before an APK update.

OpenCode LongCat audit invoked read-only with a 120-second timeout. It produced only an introduction, no diagnosis or delivered changes. Primary agent implemented the candidate changes; no associate success is claimed.

## Resume safely

Repository `sanaa-vps:/var/www/cards.sanaa.ug/Sanaa-Agent` is heavily dirty; preserve all unrelated changes. Scratch `/tmp/amara-daily-schedule-20260930` contains private device evidence and complete edited files. Build logs `/tmp/amara-build-101.log` (initial pass), `/tmp/amara-build-101-final.log` (pass after identity checks), `/tmp/amara-build-101-certified.log` (pass including Doctor pause visibility), and `/tmp/amara-build-101-installed.log` (final pass after bounded diagnostics). Only the final APK whose hash is given above should be installed.

ADB broadcasts for unregistered calibration actions MUST use explicit component `co.sanaa.agent/.receivers.ProofOfConceptReceiver`; `-p` plus an unregistered action returns result0 without executing the receiver. New OPPO journal window/export `/sdcard/Android/data/co.sanaa.agent/files/evaluation/evaluation-1790749997128.jsonl`; old OPPO window ended mid-morning. Export current paths from native logs; do not rely on old window files.

Do not force-stop either phone just to test restart again. Prior force-stop required operator-assisted Accessibility restoration, not autonomous self-healing. Inspection holds are bounded and must be released after tests.
