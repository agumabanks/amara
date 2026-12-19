# Amara device audit · 19 December 2026

**Both phones were running at inspection. OPPO’s last verified WhatsApp delivery was on 18 December, more than a day before its logout screen appeared. TPS ran out of power overnight.** The most widespread delivery problem was WhatsApp Group Status. Only one of 71 attempts had a verified receipt.

The 48-hour window starts at 23:15 on 17 December and ends just before 23:15 on 19 December, East Africa Time. Follow-up service checks are outside the counts. Times below are local.

## Delivery results

Each row counts distinct work IDs by their last recorded delivery state in the window. Verified means Amara recorded evidence in the app. Public visibility, reach and sales were not independently checked. Uncertain and pending actions may have reached their audience. Keep all 86 of them held for review.

| Device and action | Verified | Uncertain | Failed | Pending | Last verified |
|---|---:|---:|---:|---:|---|
| TPS TikTok post | 25 | 2 | 1 | 0 | 19 Dec 22:55 |
| TPS Instagram | 18 | 7 | 0 | 0 | 19 Dec 23:00 |
| TPS WhatsApp group post | 9 | 7 | 1 | 1 | 19 Dec 14:22 |
| TPS WhatsApp Group Status | 0 | 30 | 25 | 0 | — |
| TPS WhatsApp My Status media | 0 | 0 | 5 | 0 | — |
| TPS TikTok Story | 0 | 11 | 1 | 0 | — |
| TPS TikTok public comment | 0 | 1 | 8 | 0 | — |
| **TPS total** | **52** | **58** | **41** | **1** | |
| OPPO TikTok post | 16 | 1 | 3 | 0 | 19 Dec 22:44 |
| OPPO WhatsApp group post | 4 | 0 | 2 | 0 | 18 Dec 15:54 |
| OPPO WhatsApp Group Status | 1 | 12 | 3 | 0 | 18 Dec 08:18 |
| OPPO WhatsApp owner notification | 0 | 2 | 0 | 0 | — |
| OPPO TikTok Story | 0 | 12 | 1 | 0 | — |
| OPPO TikTok public comment | 0 | 0 | 10 | 0 | — |
| **OPPO total** | **21** | **27** | **19** | **0** | |
| **Both phones** | **73** | **85** | **60** | **1** | |

TPS verified 18 actions on 18 December and 34 on 19 December. OPPO verified 13 and eight respectively. All eight on OPPO on the 19th were TikTok posts. Neither phone logged a delivery in the opening 45 minutes on the 17th. Work can stop before the delivery stage, and repeated attempts can produce multiple work results for one planned post. The preparation counts below are separate.

## OPPO CPH1933

- **WhatsApp session.** On 19 December, Amara started a group job at 21:55:44. Android first showed regular WhatsApp's companion logout screen at 21:55:53. Amara reported an unavailable search control at 21:56:18 and skipped the send. Android showed phone registration at 21:56:30. This establishes when the screen appeared. The precise unlink time and cause are unknown. WhatsApp Business is a separate installation.
- **Before logout.** A group post failed at 12:31. Group Status attempts at 13:08 and 16:20 were uncertain. Group search failed at 20:48 and 20:55. An owner alert at 20:42 also lacked proof. Five group schedules were held at inspection, including two image failures, two search or destination failures and one missing receipt.
- **Time paused.** Three recorded Amara power pauses totaled 23 hours 11 minutes. Approximate intervals were 02:06–03:27 on the 18th, 18:39 on the 18th to 12:20 on the 19th, and 16:32–20:40 on the 19th. Intervals use recorded durations and resume checks. These were app pauses, and the phone remained booted. Amara was on at inspection.
- **Other dependencies.** TikTok account checks improved from the previous audit. None of the 54 publishing results stopped on unreadable identity. Missing images caused 32 failures. Terminal recovery failed at 21:18 and 23:13, with a verified TikTok post in between. Check Terminal startup and live shop selection after idle periods. No Instagram delivery appeared on this device. Android listed Instagram Lite.

## TPS450M

- **Power outage.** The last work result before the gap was at 22:11 on the 18th. The battery reached 0% at 00:23 on the 19th. Android recorded a battery shutdown and a boot around 12:33. Evaluation resumed at 12:39 and work results resumed at 12:40. The work gap began before the battery reached zero. Check continuous charging and alert on falling charge and missed heartbeats.
- **TikTok recovered on the 19th.** Of 124 publishing results, 76 identity failures belonged to 27 work keys. All occurred before the 19th. Of 814 navigation holds across profile reads, 727 showed an unfocused comment prompt with resource ID es8. Reproduce this layout separately from a focused or typed draft. Require visible owner evidence. No identity failure recurred in publishing results on the 19th.
- **WhatsApp groups.** Sixteen schedules were held. Four lacked combined photo, caption and outgoing evidence, four lacked an exact destination, three were admin-only, two had missing images, two lacked a verified composer and one had a possible earlier dispatch. The 12:59 group action on the 19th remained pending. At 13:04 Amara skipped a further attempt. Three late sent markers elsewhere left the original receipts unchanged.
- **My Status.** Four checks found additional sharing destinations and one could not confirm status selection. Preserve the audience until the owner reviews sharing settings.

## Repair priorities

1. **Restore OPPO WhatsApp with the owner and detect lost sessions explicitly.** Confirm the intended linked account on the phone. Recognize logout and registration screens before searching for groups. Pause only the affected channel, surface one owner alert through a working channel and require a fresh session check before new work. Test with saved screen states without sending.
2. **Fix Group Status verification.** TPS stopped 25 times before Send. All 30 accepted Send actions remained uncertain. Twenty checks still saw the editor, seven lacked owner evidence, two had the wrong time and one lacked artwork proof. OPPO stopped three times before Send. Of 13 accepted actions, eight lacked the viewer, two lacked owner evidence, one lacked artwork, one still showed the editor and one verified. Test delayed read-only checks against existing evidence, matching the exact group, owner, time and artwork. Never use another Send to test delivery.
3. **Check the exact images used by the final render.** All 50 TikTok HTTP 404 outcomes followed render start. All 16 affected service listings later had verified TikTok posts on the same phone. The four largest clusters were OPPO service 215 (9), 175 (6), 17 (6) and 130 (5). TPS service 48 had five. Capture the selected template, gallery slot, anonymized asset identifier and response status at preflight and render. Compare the selected media before binding. The logs cannot establish whether the same URL or gallery slot later worked. Avoid blocking entire listings. Five more WhatsApp work results had image 404s. The separate backend HEAD probe returned 404 and only establishes reachability.
4. **Review the reply setting and reduce notification noise.** Both devices reported WhatsApp automation off and inbound replies enabled in every health sample. Both switches must be on for automatic replies. The ledger recorded 19 direct and 775 group observations on TPS and 293 direct and two group observations on OPPO, all paused. No verified customer reply appeared. The two uncertain OPPO notifications were addressed to the owner. Intake also contained 3,165 unreadable notices across 27 notification keys on TPS and 581 across two keys on OPPO. These counts cannot establish how many customers need a reply. Preserve settings and review fresh conversations individually.
5. **Resolve remaining channel holds.** TikTok Stories had 23 uncertain results and two failures. Public comments had 18 failures and one uncertain result. Test Story evidence and comment navigation separately. Review the seven uncertain Instagram receipts on TPS. Both devices reported YouTube upload restrictions requiring owner review. Keep earlier uploads parked. Each device also logged five order-confirmation escalations requiring an approved workflow. These may overlap across devices.

## Runtime and evidence

Both phones ran Android 11 and Amara 0.10.523 build 544. Both full installed APK hashes matched the archived candidate for commit `5633292a00a0900fd50bd5af0cb960302ebb47f2`. SHA-256 was `c6dba79ca7d1195904eda535237d4b6aa46d6d5185eccc52b1b5d2ed719d069b`. The current workspace declares build 250, so code checks used the archived build's revision. The first 18 minutes on OPPO included three ledger events on build 543.

| Live check | TPS450M | OPPO CPH1933 |
|---|---|---|
| Agent, accessibility and notification listener | Running | Running |
| Overlay | Running | Absent on repeated checks, permission allowed |
| Power, battery and available storage | AC, 100%, 17 GB | AC, 54–55%, 63 GB |
| Latest acknowledged heartbeat at the 23:20 check | 23:20:06 | 23:19:37 |
| Safety governor | Normal | Normal |
| Health samples reporting a stale loop | 0 of 565 | 0 of 399 |
| Active Promote campaigns | 0 | 0 |
| Queue entries marked for review across all dates | 732 | 1,150 |
| Of those, created during this window | 2 | 2 |

The queue totals include historical items. Health reports also contain older unresolved issues. Neither figure measures new failed deliveries. Both phones observed the same Terminal shop during the window. App exit records showed no later recorded Amara crash after the update. The OPPO overlay absence did not prevent work from running.

The audit compared Android activity, service, package and power records with Amara's sales ledger, evaluation journals, health, safety, work queue, campaigns, intake and outboxes. Ledger event IDs matched the readable daily exports for the window on both devices. A malformed TPS export line did not leave an unmatched in-window ledger event. SQLite integrity checks passed on the snapshots used. The first live OPPO intake copy had an inconsistent reply-wait table. The intake table passed separately and a fresh full copy passed. This does not establish on-device corruption.

The audit made no phone changes, sends, replays, account changes, installations or audience changes. No app release was produced.
