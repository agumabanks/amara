# Amara daily posting and unattended-readiness hardening

Status: version0.10.88/code101 installed both phones at13:33 with data retained; all1340 Android tests, debug assembly and release Kotlin compilation passed. New signed-shop/live-account identity checks PASSED on both phones at13:35, without posting. Daytime testing exposed three account-check failures under100 and rest-of-day TikTok pauses on both; these pauses are preserved. Original plans/timestamps unchanged. Follow TIKTOK_STALL_20260930.md for final device evidence and the outstanding owner-approved fresh-post test. Unattended-ready sign-off is still withheld.

## Existing behaviour inspected before edits

TikTokWorkSource proposes comment work every 30 minutes and posting work when TikTokCadence.dueAt() is reached. TikTokCadence stores interval and next due time in tiktok_cadence preferences. The owner interval lives in SecureConfig.tikTokPostIntervalMinutes (encrypted settings); a settled opportunity advances that interval. YouTube ShortsWorkSource checks enabled/channel/soundtrack rights, signed shop, ShortsCadence receipt limits, youtube_shorts.next_at and interval preferences, and its existing daily cap before selecting the oldest same-shop prepared source. Both feed WorkQueue in amara_work_queue.db. Shorts media has a separate shorts_queue.db; immutable effect receipts remain in memory storage.

Fixed interval remains the default and remains selectable. Daily mode is an explicit owner setting per platform on each phone. During the owner-approved live test, both platforms were enabled in daily mode after observing the social account and rechecking the signed-in Terminal shop on each phone.

## Implemented daily mode

- Weighted minute sampling creates one immutable account/date plan. Default date zone Africa/Kampala. Defaults TikTok 40–50 (ceiling 50) for both Soko24/Hosa and Sanaa Media, YouTube 8–14 (ceiling 14); never defaults to 80.
- Plans and slots persist in the existing work queue database. Additive tables, SQLite user_version remains 1 so old APKs can still open the queue on rollback. No queue, receipt, chat, or user data is deleted by this migration.
- Internal planning runs even offline or in quiet hours using the previously owner-bound account/shop. Candidate101 also permits internal proposals using that exact saved binding when Terminal cannot refresh its short lease in the background. This lets SCREEN execution reopen Terminal. Preparation/execution and dispatch still require fresh signed shop identity and live channel/account checks; the cached binding authorizes no external action.
- Shop changes on the same social account cannot create a second daily allowance. That day's plan retains its original shop and is held rather than regenerated for the new shop. A different account gets its own plan.
- Startup skips all past slots. A running heartbeat has at most 60 seconds of tolerance to claim a slot; queue admission expires after two minutes; already-started preparation is limited to ten minutes and must pass dispatch-time guards. Missed slots never become a catch-up burst. Claim-before-offer crash loses a slot, not a duplicate send.
- Both generated timestamps and final irreversible dispatch enforce quiet hours, minimum gap, hourly cap, and daily ceiling. Existing owner/device quiet/budget/safety restrictions still apply. Prior fixed-mode receipts count conservatively at cutover; legacy TikTok receipts lack account handles, so recent phone-side receipts are not guessed away as another account's activity.
- Final account-health warning checks stop recognised captcha/security, rate, and account restriction surfaces. They do not solve captchas, dismiss restrictions, or bypass account safeguards.
- A failed or warning outcome halves remaining slots (rounding down), keeping retained opportunities spread through the day. Three consecutive failures/warnings pause the account for that day and notify the owner. Verified success resets the streak. Neutral missed/policy skips do not become invented publication failures. Duplicate outcome callbacks cannot apply back-off twice.
- A restart after dispatch preserves the uncertain opportunity, reduces remaining work and never replays it. Pause notifications are persisted until acknowledged after reporting.
- Existing product/creative selection remains in its existing executors. PostingSlot.bind() is the timing-to-content hook; YouTube retains the original source-key prefix used by upload receipt reconciliation.
- Durable post/outcome logs include timestamp, platform, account (explicitly unknown if legacy identity is unavailable), shop, listing ID, and post reference when available. Verified actual counts are separate from requested/planned counts. No unavailable URL is invented.

## Config schema

Native bridge getDailyPostingSchedule(platform) returns platform/account/shop/mode, a config JSON string and days JSON string. saveDailyPostingSchedule requires that same current signed shop, exact account, mode and validated config. Mode is `fixed` or `daily`.

```json
{
  "daily_min": 40,
  "daily_max": 50,
  "daily_ceiling": 50,
  "quiet_start": "23:00",
  "quiet_end": "06:00",
  "hour_weights": [0,0,0,0,0,0,1,3,4,3,1,2,4,4,2,1,2,3,4,5,5,3,1,0],
  "min_gap_minutes": 8,
  "hourly_cap": 5,
  "failure_keep_fraction": 0.5,
  "pause_after_failures": 3,
  "timezone": "Africa/Kampala"
}
```

YouTube changes only daily_min=8, daily_max=14, daily_ceiling=14. Config is stored per account on each phone. The account's plan snapshots its config; edits affect future plans and do not regenerate today's schedule. Invalid ceilings/ranges, times, zones, weights and limits are rejected rather than silently clamped. The screen exposes every field, expandable hourly weights and requested/planned/verified day counts. Existing interval controls remain available.

Tables: posting_configs, posting_plans, posting_slots, posting_events. Plan identity is platform + case-normalized handle + date, local to the phone. Shop is immutable plan metadata, not an extra daily allowance key. Slot states distinguish planned/claimed/dispatched/verified/uncertain/failed/skipped/missed/backoff/paused. Old delivery receipts are not mutated.

## WhatsApp / TikTok fixes in this candidate

- WhatsApp media picker waits up to six seconds for Send/Next after exact recipient selection. It stops immediately after one accepted Send and never presses another Send or Next afterward. Regression checks cover delayed Next, revoked permission, missing controls and one accepted dispatch.
- Quiet-hours review retirement excludes active or verification-pending effects and recent receipts, even when the originating review row is old. Old unknown receipts remain unknown.
- TikTok comment work now gets bounded signed-shop session recovery before discovery, like posting work.
- Community profile/discovery/model preparation is bounded, with a pre-dispatch budget boundary. Exhausted preparation is a deferred observation, not a fake successful comment or a publication breaker failure. The comment lane has a bounded 180-second envelope for preparation and verification.
- Removed synchronous cloud backup from the community outcome path. Local work is saved first; existing independent internal sync handles backup. An outage must not turn a completed local interaction into an outer timeout.
- Source discovery exceptions now persist as privacy-safe Doctor blockers and evaluation events, with recovery events when the source becomes available. Coroutine cancellation is propagated rather than swallowed.
- Live TPS ANR at 06:36 Kampala exposed a planner/queue lock inversion: DailyPostingStore re-entered the SQLiteOpenHelper monitor inside its transaction while dashboard readers held that monitor waiting for the transaction's connection. The scheduler now lazily caches the shared connection on first background use. A deterministic regression test holds the helper monitor in another thread and confirms an existing plan transaction completes without acquiring it again.
- Interval tasks also pass the final-tap scheduling guard, so switching to daily mode during media preparation cannot leak an unscheduled post.
- An explicit owner maintenance timezone takes precedence over a commercial-policy timezone; malformed zones fail safely or fall back to a valid configured zone.

OpenCode LongCat was used for two bounded associate sessions (community audit and UI). Both timed out with transport errors before delivering edits; primary completed the implementation. Do not credit those sessions with finished code or tests.

## 14-day simulation

Seeded runs for 1–14 October 2026, Africa/Kampala. Each timestamp checked for correct date, exclusion from quiet hours, uniqueness, minimum 8-minute gap and hourly cap 5. Configured default weights were used, not uniform sampling.

| Account | Daily planned counts for 14 days | Quiet / gap / hourly violations |
|---|---|---|
| Soko24/Hosa TikTok | 40, 41, 47, 48, 46, 47, 46, 42, 43, 40, 41, 45, 49, 40 | 0 / 0 / 0 |
| Sanaa Media TikTok | 46, 47, 47, 42, 44, 41, 42, 45, 49, 46, 41, 40, 46, 41 | 0 / 0 / 0 |
| YouTube Shorts | 8, 11, 12, 12, 8, 14, 12, 11, 12, 11, 11, 11, 13, 8 | 0 / 0 / 0 |

These are generator simulations, not live publication counts, and the account names label independent test fixtures rather than prove live login identity. Impossible capacity is reduced and logged. Restart tests reopen the real SQLite helper and preserve the exact saved plan, skip elapsed slots, and prohibit duplicate claims. Real Android kill/restart verification is being performed separately after the owner-approved installation.

Simulated failure back-off: 49 remaining → 24, 23 → 11, 10 → 0 with the account paused on the third consecutive failure. Outcomes and pause notifications are durable and duplicate callbacks cannot repeat the reduction.

## Live account and plan observation

| Phone | Signed shop | Observed account | Today's saved plan |
|---|---|---|---|
| OPPO CPH1933 | 708:128, Sanaa Media | TikTok @sanaamedia | 40 |
| OPPO CPH1933 | 708:128, Sanaa Media | YouTube @soko24-co | 12 |
| TPS450M | 319:37, Soko24 | TikTok @soko24.co | 44 |
| TPS450M | 319:37, Soko24 | YouTube @soko24-co | 8 |

The YouTube channel is currently shared across the two phones. Do not infer that OPPO has a separate Sanaa Media channel. Per-device independence does not provide cross-phone account-level volume coordination when the same channel is used twice; owner choice requested.

Before/after real force-stop-and-restart timestamp hashes (sorted plan_key/slot_key/at rows) MATCH: OPPO `315a87feca6fc9d8785e517ee52d50820ac15b0760c463e3c2a939a258bc507d`; TPS `2b227c2e580a6170617d6dfddff4fb532e986145ebf4b123c846f3b06b131a69`. No external work was in flight before killing either app. Each restarted phone marked three elapsed slots MISSED and retained 49 future slots; no replacement plan, duplicate or catch-up burst was observed. This tests real app force-stop/relaunch, not a full phone reboot or mid-dispatch crash.

Final verification: 1,330 Android tests, zero failures/errors; debug assembly and release Kotlin compilation passed. 50 Flutter tests passed earlier in this mission. APK SHA256 `5ae1cd850992ccb670fddd816b7f7ab38699b1cb51efc27ed76d29d0a3f86d94`. Both Android package managers confirm version 0.10.86/code 99; TPS installation time 06:49:30 and OPPO 06:49:54 Africa/Kampala, 30 September 2026. These are debug test installations, not a signed release-distribution approval.

After restart, TEST_DAILY_POSTING_CHECK returned the original TikTok plan on each phone and the community owner task was ACCEPTED promptly on both. No new AndroidRuntime fatal appeared in that startup checkpoint. Task acceptance is not a verified public comment; inspect subsequent outcomes before claiming community success.

## Still required before unattended-ready sign-off

Complete real process kill/restart checks and follow-up live tests on version 99. Real Naalya E-Trade photo/caption/delivery reconciliation and WhatsApp Status publication remain unconfirmed from the preceding checkpoint; do not replay uncertain effects. TPS channel @soko24-co is detected, but a TPS Short upload is not yet proven. Verify commenting on a bound post, not merely feed reading or deferred model work. Resolve actual Groq throttling/capacity, manager contact and commercial policy timezone/catalogue session issues where still present. Both phones report a missing manager number; user confirmation requested before treating the Sanaa test number as the manager. Long-duration on-device testing must cover OEM background limits, owner take-over, missed slots, media/audio rights, account warnings and safe recovery.

No claim of A+ autonomy, guaranteed account safety, sales growth or unattended-ready status is made by this candidate. The high requested posting defaults are owner-specified targets, not proof that a platform/account will tolerate that volume.
