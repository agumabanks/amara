# Promote, TikTok feed and comments · second increment

The WhatsApp group work queue has **zero pending or review-held broadcasts** in the fresh export. All 81 broadcast rows in the non-completed queue export are owner-closed. Both promotion-enabled groups report paused settings. The current directory resolves all five saved groups uniquely.

## Group queue inspection

Group diagnostics were captured on 6 December 2026 at 18:08:21 UTC. The complete non-completed work queue was captured at 18:13:27 UTC. The source export reads every queue row whose status differs from COMPLETED. Counts below describe that export. [Sanitized counts](group-queue-20261206.json)

| Check | Finding |
|---|---|
| Total non-completed queue rows | 2,106 across all modules |
| Broadcast rows | 81, all OWNER_CLOSED |
| Group-addressed broadcast rows | 78, all OWNER_CLOSED |
| Current directory matches | All five saved groups resolve uniquely |
| Promotion-enabled groups | Two, both paused, with 120-minute intervals |
| Other groups | Three with promotion disabled |
| Read-only group recovery rows | 57, all OWNER_CLOSED |
| Rows whose group ID is absent from the current directory | 57 across 12 retained ID hashes, all OWNER_CLOSED. Of those rows, 41 are read-only recovery rows. |
| Current groups with linked delivery receipts | Three have a latest linked VERIFIED receipt |
| Retained unresolved effect counts | The diagnostic reports 30, 9 and 13 for those three groups. These historical transactions remain part of the evidence. |

The export contains no pending broadcast to claim or retry. Every exported broadcast row is owner-closed. Paused promotion settings explain the absence of scheduled group promotions. Completed deliveries are retained in the receipt history and excluded from this non-completed-row query. A controlled resumption would need to respect current group consent, campaign state and any still-effective uncertainty hold.

The same queue export contains 22 TikTok feed items needing review, three owner-closed feed items, one pending comment item and three owner-closed comment items. TikTok posting, comments, social discovery and notification replies were enabled in the settings snapshot. The loop was executing, with the owner switch on and inspection hold off. The pending comment row had attempt zero. Its snapshot omits the dispatch lease, so this evidence cannot determine whether that row was waiting or executing.

Direct database streaming timed out. The inspection recovered through the existing read-only observation exporter and a compressed journal transfer. The full queue snapshot contains all 2,106 non-completed rows. Private source captures remain outside Git under `/var/www/cards.sanaa.ug/amara-growth-evidence-20261206-180815`.

## Promote repair

The new regression reproduced four creative failures before the fix. `PromoteCreativeBuilder` rejected all ISO control characters, including the newline used by its own caption factories. Both TikTok and WhatsApp group campaign captions were affected. The validator now accepts newline while preserving rejection of other control characters and the destination caption-length limits.

The campaign path also rebuilt its ad without the headline already produced by the headline planner. A long catalogue title could therefore fail local headline fallback after preparation had succeeded. The TikTok and group executor paths now pass the prepared headline through the campaign builder and TikTok content factory.

The regression set covers multiline copy, campaign offer and CTA, expired discounts, the primary/supporting product relationship, a planned headline for a long title, nonprinting controls and an oversized caption.

## TikTok feed research and commenting

This increment treats feed improvement as TikTok creative quality and business-relevant discovery.

- A community session refreshes its offering title and price from the exact current shop catalogue row. Research queries and reply facts follow the current offering. The original published caption and identity stay in the context as evidence.
- Missing, duplicated or differently scoped catalogue rows produce a held outcome. A session must match the selected account and current signed shop.
- A publication checkpoint can recover its retained payload from the existing Shorts source archive after the original work-queue payload has gone. This read requires a verified TikTok publication receipt for the selected account and a payload bound to the current shop and account.
- A valid checkpoint avoids opening the archive. An uncertain publication, another capability or another account cannot authorize the recovery path. The archive keeps its existing publication state.

Tests exercise refreshed prices and titles, unchanged source payloads, removed and ambiguous offerings, wrong shop/account, legacy missing facts, lazy archive lookup and context recovery using the actual queue stores.

## Validation and release scope

The isolated candidate is committed as `e0efec64157990c9f2f433a44ac2ca4528d9c628` on `mission/paid-growth-slot-receipts`, building on commit `012fff9`. Initial direct Kotlin/JUnit checks passed seven creative tests and five context tests. The Gradle run passed **120 tests across 20 suites**, with zero failures, errors or skips. It retained the 107 previous selected cases and added 13 regressions. Coverage includes Promote, community work and profile reads, topics, product and group captions, creative direction, social policies, controls and storage. The transaction-boundary check passed across 515 Kotlin files. [Test evidence](growth-increment-tests.json)

Source changes require candidate phone validation before their live success rate can be measured. The installed OPPO remains the baseline for the queue observations above. The existing profile-read and device creative-render failures remain field acceptance items in the mission.
