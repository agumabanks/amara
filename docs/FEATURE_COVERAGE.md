# Consolidation feature coverage

The entire newer Android/C++/Android-test input was retained byte-for-byte. This table identifies preserved surfaces; it does not claim unit tests prove every real phone behavior. Original hashes and all historical-copy comparisons are retained outside the repository in the source-convergence evidence packet.

| Surface | Consolidation treatment |
|---|---|
| Accessibility, service/startup recovery, owner power/grace/stop | Android source unchanged; no system permissions or services changed on phones. |
| WhatsApp conversations, lead schedules, follow-ups, groups and Status | Newer coverage/campaign, exact-recipient verification and uncertainty suppression retained unchanged; four known Android test failures remain explicitly recorded. |
| Contact classification, shop isolation and Soko identity/edit approval | Android and current Flutter flows retained; separate Soko application's source was not imported into Amara. |
| TikTok posts, sound/profile/search/comment/Story behavior | Complete final local matcher, empty native-comment hint caller and regression test retained. No replay or verifier weakening added. |
| YouTube Shorts source queue, cadence, account binding and existing reconciliation | Source unchanged; existing proof-aware gate unchanged. No Phase4 reporting, aging alerts or evidence-capture implementation added. |
| Instagram publication/editor recovery and own-source eligibility | Source unchanged; current Settings UI retained. |
| Creative image/video rendering and native pixel conversion | All source and tests retained; gallery fixtures are tracked; native test is part of release validation. |
| Revenue, outreach consent, sales evidence and health/owner alerts | Android source unchanged; no inferred revenue or delivery introduced. |
| New Home/Doctor/Market, lazy tab startup and contact classification UI | Retained, with recovered modern tests included in the default suite. |
| Earlier Market campaign/reply/sourcing/opportunity displays | Restored as read-only expandable sections; no data generation or publishing action. Dedicated tests check visibility and absence of action calls. |
| Research query preparation and stale evidence warning | Retained alongside newer immediate research option; Use query only changes input. |
| Price proposal | Current absolute owner-entered price retained; old forced-percentage test updated, exact-price and approval/no-apply assertions remain. |
| Background Settings | Update check now honors active/lifecycle state, matching existing refresh guard. |

No old helper or test is restored solely because its name disappeared. Examples of superseded contracts (four-day leads, modern fresh-upload proof, renderer/category policies, posting health policy) are recorded in historical-review.json. The preserved older source locations remain available for future disputes; nothing in the old repositories was reset or deleted.

Future feature changes require their own behavior test and supervised device checks where Android UI or an external app is involved. A clean Git status means reproducible source bookkeeping, not a guarantee of bug-free behavior.
