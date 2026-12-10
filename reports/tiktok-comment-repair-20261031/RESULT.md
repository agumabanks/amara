# TikTok commenting device repair — 31 October 2026

Status: public comment delivery and the final automated author verification passed on the OPPO. Community discovery was exercised on the device; follower growth is not certified.

The connected OPPO CPH1933 began on 331 / 0.10.313. Repairs were built from its canonical source `3f6ad40b15e6b09a9be901c956abe9a42422c285`, isolated at `/tmp/amara-tiktok-repair`, to preserve newer installed behavior absent from the dirty main workspace. The adjacent `installed-source.patch` records the final candidate against that baseline.

Latest installed candidate: **354 / 0.10.336**. APK `/tmp/amara-tiktok-repair/app/build/outputs/apk/release/app-release.apk`, SHA-256 `546c1767066afcee14c405dc758ae07bc61fe647209cf36359fb682076b53e7a`. In-place ADB installation returned Success. Continuity signing uses the existing certificate `83a1760330649b8de634583dde0a3ec853751fcdddea41fbf2cf026315960729`.

Final broader automated validation passed: **358 tests in 67 suites**, zero failures, errors, or skips. This covered TikTok actions, social policy/account identity, TikTok modules and work sources, and business-cycle behavior. Release assembly and `apksigner verify` passed. Device UI verification is distinct from these automated tests.

Changes include bounded search navigation timing; the observed `eq2` comment button with semantic checks; `ekm` editor, `d1q` send, `wla` comments header, `f62` comment text and `ep7` delivery time; rebinding the editor after focus changes its subtree; and author-handle verification when the accessibility profile name differs from the visible name. An explicit DUMP-protected owner test queues normal governed community work. Its priority remains below customer replies, and separate explicit proof work avoids recurring promotional turn limits. A separate read-only WorkManager diagnostic inspects the most recent uncertain comment without sending or changing its receipt.

Device evidence:

- Community searches opened readable posts in roughly 31–42 seconds, exceeding the former 20-second limit.
- The updated button selector opened the comment sheet on the phone. Editor and send variants were captured from native accessibility observations.
- A governed public-comment attempt reached send and was recorded UNCERTAIN because its author could not be proven by the old name comparison.
- The read-only check found the exact stored post and displayed the published comment under **Sanaa media**, with a delivery age of **44m**. See `published-comment.png`.
- The main profile visibly says Sanaa media / @sanaamedia, while native resource `t8f` reports **Sanaa media1**. Verification now requires the exact author-profile handle instead of removing digits from names.
- After reconnection, the final read-only inspection result was collected from `evaluation-1793430590049.jsonl`. At `1793431276644`, `tiktok_comment_author_check` reported **matched: true**, **header_observed: true** for the exact stored post. At `1793431280196`, `owner_comment_read_result` reported **post_found: true**, **comment_verified: true**, **publication_attempted: false**. The earlier failed lookup remains in the evidence for context. See `device-verification.json` and `verified-author.png`.

Uncertain comments and publication receipts were preserved. No uncertain comment was resent. Temporary inspection holds are bounded; the final diagnostic releases its hold in `finally`. The owner switch was ON in the last fresh observation. This proves a governed public comment was delivered and the final build can verify its author by handle. It does not prove a new send and receipt transition on the final build, or establish follower-growth causation.

## Subsequent quality and recurring-loop audit

The later device export `evaluation-1793460395749.jsonl` shows both commenting switches enabled and a configured interval of 19 minutes. Historical comment states total 10 VERIFIED, 32 UNCERTAIN and 51 FAILED; these are cumulative history, not the success rate of the installed repair. Recent community opportunities yielded to priority work twice, then encountered unreadable discovery and an unavailable own-account identity. A later community turn used an effective interval of 38 minutes. Thus the successful comment and author check do not establish a consistently completing recurring loop. The relevant exported events and latest community summary are preserved in `comment-loop-audit.json`.

Source rules require a caption-supported response of at most 150 characters, model relevance at least 0.8, no exact repeated recent response, and no links, mentions or listed solicitation phrases. Model instructions additionally forbid sales pitches and request useful specific observations. These language instructions are not all enforced by the deterministic validator: the proven comment's phrase “our wrap-around tunic” is promotional despite its topical relevance. Delivery evidence therefore does not certify consistently high editorial quality.

The loop reviews at most four posts and dispatches at most one comment per pass. Reservations limit it to 12 attempts in a rolling 24 hours, one creator per 24 hours, with at least 45 seconds between reservations. After a verified publication, a bounded continuation can schedule up to 12 passes within a 25-minute window, each subsequent pass eligible after at least 60 seconds, subject to scheduling and priority gates. These are limits, not guaranteed throughput. An uncertain dispatch is retained without resend. Latest profile observation is 852 followers; the previously observed 851 does not establish that commenting caused the change.
