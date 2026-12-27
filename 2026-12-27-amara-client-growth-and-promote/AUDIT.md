# Where Amara loses marketing value

27 December 2026 · Main `5ddf6612e414d13a8cdec6e94c47d90f76be9be1` · Android build 554

**The largest gap is between the promise a shop makes and what Amara measures afterwards.** Promote can prepare media, schedule eligible destinations and keep delivery receipts. Brand drafting, buyer conversations, demand analysis and accounting have their own rules. A well-written ad can invite a reply the sales counter will discard. A generic message can receive more sales credit than that ad.

This review covers the whole tracked tree and selected adjacent Cards server code. It builds on the [first audit](../docs/audits/2026-12-27-amara-business-readiness.md). New reproductions use synthetic inputs. They demonstrate behavior in the named components, without measuring its frequency in client data.

Paths beginning with `core/`, `modules/`, `actions/`, `api/`, `workers/` and `MainActivity.kt` are relative to [Android Kotlin](../app/src/main/kotlin/co/sanaa/agent). Flutter screen paths are relative to [Flutter screens](../flutter_ui/lib/screens). Cards paths start at the parent Laravel application outside this Git revision.

## Findings by commercial consequence

| Finding | Evidence | Consequence for the shop | First fix |
| --- | --- | --- | --- |
| F1 · Offer credibility | Compiled builder accepted an impossible discount | A customer can be shown terms the owner cannot honour | Validate claims before preview and again at dispatch |
| F2 · Buyer intent | Compiled inquiry counter missed sizes and counted a complaint | Demand signals can reward the wrong campaign | Test each invitation with its expected replies and negative cases |
| F3 · Campaign coverage | Compiled schedule omitted selected destinations | The client can assume TikTok is covered when it gets zero slots | Preview the exact allocation and freeze it for approval |
| F4 · Brand direction | Repeated opening reproduced, brand path traced | Amara repeats a script despite different products and owners | Add shop-specific pitches and track each creative by destination |
| F5 · Artwork | Renderer policy differs across paths | A reviewed ad can fail the owner's headline standard | Enforce the same typography rule in every renderer |
| F6 · Client separation | Synthetic dashboard queries combined two shops | An owner could receive another shop's performance in aggregate | Scope queries, consent and evidence before client reporting |
| F7 · Orders and refunds | Local server projection and SQLite extracts tested | Missing or duplicated transactions distort product rankings | Reconcile records and changes under stable IDs |
| F8 · Results and attribution | Production code and earlier probes | Verified work cannot yet establish growth | Link an exact action, response and verified purchase |
| F9 · Delivery and operations | Cancelled state reproduced, historical receipts reviewed | Unresolved work can look indefinitely pending | Show overdue proof, device and corrective action separately |
| F10 · Learning and deployment | Production code and local baseline comparison | Existing tests allow misleading success signals | Test complete business journeys and verify deployed contracts |

## F1 · A claim can enter the caption without a real offer

The catalogue form passes free-text label and amount. The Android bridge constructs a discount without explicit dates. Its validation covers presence, length and optional date ordering. The caption builder appends active discount text. Using an in-stock fixture, **“Weekend offer” with “120% off” passed validation and appeared in the generated group caption**. No ad was sent. The test stops at creative construction. Separate seasonal checks and later publication guards still matter.

The existing Studio path already checks selected catalogue terms and stale data. Reuse those checks. Require the exact item, unit, approved original and current price, effective dates, currency and owner terms for a numeric offer. Derive savings and reject contradictions across artwork, caption, upload and catalogue. An unverifiable poster should go to review. Price visibility and the response route should agree across formats.

Sources · `promote/promote_screen.dart:1097–1119,1328–1341`, `MainActivity.kt:1493–1506`, `core/promote/PromoteCampaign.kt:106–131`, `PromoteCreativeBuilder.kt:48–78`, `core/AdStudioSettings.kt:138–180`, `core/work/WorkExecutor.kt:1705–1726,2306–2324`.

## F2 · The campaign should recognize its own invitation

Studio's footwear story explicitly asks for “ARTEMIS” plus a size. Both conversation paths can supply free text without an explicit product ID. Ingestion uses approved product terms and limited prior context, then tests for commercial keywords. Each test below used an isolated customer and the approved product Artemis.

| Message | Observed inquiry outcome | Proposed handling |
| --- | --- | --- |
| ARTEMIS 42 | Refused | Size request when the item and reply context are unambiguous |
| Do you have Artemis in black? | Refused | Colour inquiry, current availability still needs verification |
| I do not want to buy Artemis | Recorded | Decline, protect from unwanted follow-up |
| My Artemis order is late | Recorded | Service recovery, exclude from new purchase demand |
| How much is Artemis? | Recorded | Price inquiry |
| How much is this? | Unresolved | Ask which item if no reliable context exists |

The probe exercises inquiry admission. It does not show a message was sent or that another suppression layer failed. Use separate decisions for classification, permission to reply, permission to follow up, and campaign attribution. Store a restricted link from approved listing ID to current names, variants and expected replies. A bare keyword cannot prove which channel caused a sale.

The earlier audit's follow-up problem remains relevant. The worker omits fields the executor needs and assumes queue acceptance. The final guard receives a null product. Keep all existing opt-out, consent and identity checks. Test the actual producer and executor together using a fake sender.

Sources · `modules/BuyerStory.kt:45–55`, `modules/HumanConversationEngine.kt:296–315`, `core/commerce/RevenueIngestion.kt:53–72`, `RevenueMetricEngine.kt:48–60,81–116`, `workers/CommercialCycleWorker.kt:97–113`, `core/work/WorkExecutor.kt:639–662,793–833`.

## F3 · Selected destinations can get zero placements

**Catalogue boosts.** The form defaults to six ads over three hours and preselects ready, allowed, unpaused destinations. The bridge adds TikTok after groups. Slots rotate through targets by index. The test used available destinations, an eligible battery and no competing reservations or quiet hours.

| Selected | Six ads actually allocated | Admission warning |
| --- | --- | --- |
| Five groups plus TikTok | One per destination | None |
| Six groups plus TikTok | Six groups only | None |
| Seven groups plus TikTok | First six groups only | None |

Supporting listings appear every fourth slot. Two selected supporting items received one appearance combined in this fixture. Treat supporting items as optional, show the exact allocation and explain omissions. Keep the requested total. Let the owner revise the plan without automatically adding messages or destinations.

**Uploaded boosts.** Saving through the launch path discovers eligible channels, may keep a feasible subset, and can activate immediately. A deferred draft can refresh its eligible targets before activation. Existing identity and readiness checks are important. The selection the owner reviewed can still differ from the final plan. Show a proposed schedule before starting. If the set, content, owner terms or account changes, show the difference and ask for review. A saved design or an editing draft must remain separate from launch authority.

| Entry path | Channel support found in the creation path |
| --- | --- |
| Catalogue Promote | WhatsApp groups and TikTok |
| Uploaded offers | Eligible WhatsApp groups, personal Status, TikTok, YouTube Shorts and Instagram |
| Business marketing drafts | LinkedIn, Instagram, TikTok, YouTube and X, under a draft-only contract |

Soko supplies catalogue and order context. Facebook, group Status and other channels should not be advertised as interchangeable Promote destinations on this evidence.

Sources · `promote/promote_screen.dart:258–284,1033–1064,1254–1274`, `promote/uploaded_offer_sheet.dart:515–523`, `MainActivity.kt:1249–1277,1443–1481,1521–1540,2947–2992`, `core/promote/PromoteCampaign.kt:144–175`, `PromoteAdmission.kt`, `core/work/sources/UploadedChannelSource.kt:18–37`.

## F4 · Creativity is split across three systems

1. **Business setup** already has a reviewed, versioned brand voice and a safe drafting workflow with consent rechecks. Its prompt treats voice as style only. I found no comparable brand profile input in Promote's creation contract.
2. **Uploaded media** can propose three arrangements with constrained text from the public brief. The caption helper chooses whether price or details comes first. This protects facts. The owner still supplies the marketing premise.
3. **Catalogue Promote** has real variation machinery. The slot number chooses a variant. For a footwear fixture with one group alternating with TikTok, slots 0, 2 and 4 all produced “Meet your next pair.” and the same generic question. A two-option hook and a two-destination rotation can repeat forever on the same destination. Additional layouts alone leave that behavior in place.

Regular Studio can bind buyer stories for footwear, receipt books and used phones. `prepareCurrent` skips that binding for campaigns. The group and TikTok branches preserve campaign captions. Reuse the helpful questions and product checks before approval. Preserve existing approved bytes, exact primary listing and the seller's copy.

The [25 December creative review](../docs/audits/2026-12-25-amara-creative.md) found 89 of 98 sampled footwear and gadget posts used the same generic prompt. It also found that the Studio listing field was blank on 123 of 128 retained records, with associations recovered from posting outcomes. Those samples span older posting paths. They cannot establish a current Promote conversion rate or a platform penalty.

Sources · `core/business/BusinessMarketingContract.kt:6–46`, `BusinessMarketingWorkflow.kt:13–33`, `core/promote/PromoteAdPlanner.kt:46–75,108–137`, `UploadedOfferCopy.kt:9–23`, `core/AdStudioSettings.kt:43–57`, `modules/AttentionAdCopy.kt:55–83`, `GroupPromotionContent.kt:16–25`, `BuyerStory.kt:65–91`.

## F5 · Promote needs the owner's headline rule in every export

The regular `actions/CommercialTitle.kt` measures layout and requests 900 weight on modern Android. For uploaded offers, `core/promote/OfferCopyLayout.kt:40–55,96–98` allows **three lines** and selects generic bold. `OfferDesigner.kt:157–179` also allows three title lines and clips a legacy drawing rectangle. The current composition uses the separate copy layout at lines 346–354. The server Shorts card in `backend/promote/app/Services/PromoteCreativePreparation.php:12–48` wraps by character count, permits up to twelve total rows including price and names DejaVu Sans Bold. These paths do not guarantee the required two lines in real 800 or 900. This is a source finding. Rendered failures on individual phones remain unmeasured.

Extend the existing 20-design, four-aspect, three-alignment layout test with long titles, explicit breaks, single long tokens, model numbers, units and contradictory inputs. Check actual typeface weight, measured width, price and brand clearance, and every preview, poster, motion frame and export. Shorten safely before reducing size. Hold impossible layouts for editing. Preserve complete catalogue titles and historical attempted media.

## F6 · Growth totals can span shops on a device

The Market bridge checks current scope and the saved review. The underlying seven-day promotion, reply and response time queries lack a shop filter. The reply table has no shop column. In the extracted SQL, one promotion per synthetic shop yielded **two verified** in the shared aggregate. Separate one-second and 90-second replies yielded **45.5 seconds** as the combined average. This is a same-database risk. No real client disclosure was observed.

Use explicit scope in every record, query, cache and export. Preserve unassignable legacy rows for restricted review. A shop switch must revoke old draft context and clear cached views. For known products maintain an ID with separate approved language aliases. The group recommender groups inquiries by product reference but looks them up by listing ID. A configured name may never match an ID.

Sources · `MainActivity.kt:1995–2001`, `core/growth/GrowthStore.kt:12–15,126–146,172–196`, `core/work/WorkExecutor.kt:1683–1687`, `commercial/commercial_screen.dart:193`.

## F7 · The recent order projection cannot support complete client accounting

The adjacent Cards reader supplies line counts and timestamps, improving on what the Android interface alone reveals. It joins order lines and limits the default response to 50 **rows**. Only catalogue requests get a continuation cursor. Android then deduplicates by ID. With 51 two-line orders the reader returned 25 distinct orders. A later refund to the oldest was absent from the next fetch. The reader verifies the shop but filters orders by seller. Two synthetic shops under one seller returned the same order IDs. Confirm the upstream seller-to-shop relationship before claiming shop-specific sales. If it is ambiguous, keep the results at seller level or hold them.

The earlier owner-sale retry defect also has a counterpart in partial refunds. The production SQL reduced UGX 10,000 to 8,000 and then 6,000 when the same UGX 2,000 adjustment was applied twice. The method accepts no source refund ID. This is a database reproduction of a potential integration defect. No production Kotlin call to the ingestion wrapper was found. Fix it before connecting a feed.

Use a change cursor covering updates, payment and refund events, stable order, line and adjustment identities, explicit paid time and a completeness marker. Keep delivery state and payment evidence separate. Reconcile basket amounts, discounts, fees and cancellations. When the source cannot supply a complete period, label totals partial. An absent row is no evidence of zero sales.

Sources · Cards `app/Services/SokoReadRepository.php:13–17,56–59,182–216`, `app/Http/Controllers/Api/AgentController.php:353–386`, Android `api/SokoApiClient.kt:32,107–144`, `core/commerce/RevenueIngestion.kt:75–104,139–157,172–176`, `RevenueMetricEngine.kt:248–260`, `RevenueModel.kt:419–430`.

## F8 · A receipt proves an action, a sale needs another link

The Promote outbox checks the saved slot and work key and sends opaque campaign identifiers, status and counters. Cards reconciles planned counts and reports the delivery state. The local Promote view displays the device's verified posts. Keep all three. They answer how much work ran. They cannot establish that a specific buyer saw the post, that the post generated a purchase or that the purchase was profitable.

The current campaign model has a primary listing or an uploaded offer, schedule, targets, discount and widgets. It lacks an explicit business objective, primary measure, attribution rule and versioned brand brief. Uploaded offers use a blank primary listing ID. A digital asset needs an optional verified product or service link to support product-level reporting. TikTok Promote bypasses normal growth recording in two executor branches. Never add dashboard totals to slot totals without deduplication.

The current production scan finds definitions alone for the named campaign touch, delivery observation, order and actual cost ingestion methods. Other delivery ledgers exist. The daily runner supplies empty sales, order and campaign lists. Direct credit can still follow an unrelated inbound message. The earlier audit demonstrated this with a question about opening hours. Require separate proof of contact, commercial interest, sale and channel contribution. Keep profit unknown until costs are sufficient.

Sources · `core/promote/PromoteCampaign.kt:11–34`, `core/work/AgentEventOutbox.kt:266–282`, `core/work/WorkExecutor.kt:2361,2451`, Cards `app/Services/AmaraControlCenter.php:48–66,164–175`, `workers/CommercialCycleWorker.kt:127–152`, `core/commerce/DailyCommercialCycle.kt:376–388,447–450`, `RevenueDashboard.kt:29–55,69–107`.

## F9 · Stopped campaigns can still need delivery review

Cancellation fills unclaimed slots as held. Existing claims survive. The progress calculation turns unresolved claims into uncertain only on completion. The expiry sweep processes active and paused campaigns. A stopped six-slot synthetic campaign after expiry still showed one pending and five held. A late outcome might resolve the claim. Show outstanding proof explicitly even after stopping, with age and the exact device, destination and action. Preserve immutable prior outcomes. Do not retry uncertain actions. Keep the distinction between an unattempted hold, late evidence, an unverified attempt and a confirmed delivery.

The [26 December field record](../Amara-360-completion-mission/WHATSAPP-2026-12-20.md) reported five of six TPS group broadcasts verified and all 15 group Status dispatches uncertain in the preceding 48-hour sample on build 553. These are separate routes. They cannot be treated as Promote-specific results. OPPO recorded no corresponding activity in that window. Later evidence in that record leaves TPS post-upgrade checks incomplete and OPPO 554 unconfirmed. This audit did not contact either phone.

Sources · `core/promote/PromoteCampaignStore.kt:102–184`, `PromoteProgress.kt:14–30`, `core/work/PromoteSlotOutcome.kt:23–72`, `promote/promote_screen.dart:413–436,604–652,739–752`.

## F10 · Improve the decision, then test the whole path

- **Stock and positioning.** The stock review highlights high and low prices. The separate market comparison sensibly requires three comparable asking prices and two identified sellers. A recent comparison is used as a trend input, although a comparable offer does not prove consumer demand. Label this as market context. Keep it separate from first-party purchases and requests. See `core/SokoSalesReview.kt:6–29`, `core/market/MarketAnalyzer.kt:18–26,255–274`, `core/growth/MarketGrowthReview.kt:12–55`.
- **Priorities.** The morning cycle still uses fixed conversion, campaign, cost, risk and fatigue values and allocates budget before final sorting. Its experiment close-out uses safety measures with a broad denominator. Rank real opportunities before applying capacity. A safe campaign still needs independent evidence of effectiveness. See `core/commerce/DailyCommercialCycle.kt:140–180,394–438`.
- **Service and learning.** The sales pilot records operational eligibility, queue decisions and outcomes. Keep this early record of blocked work. Use a separate denominator for qualified buying opportunities. Existing drafting consent is bound to the reviewed profile and model. A proposed planning feature must preserve that boundary. See `core/SalesPilotLedger.kt:22–25`, `core/work/InboundInquiryMeasurement.kt:23–60`, `core/business/BusinessMarketingWorkflow.kt:13–33`.
- **Release confidence.** All five compared Promote PHP source files matched the adjacent Cards copies. Across the 12 compared PHP files, eight matched, three differed and one was absent at the matching path. The differences include event ingestion, distribution evidence and publication coordination. Diff and test the actual contracts before deployment. No conclusion about a live server version follows from the file comparison. The first audit's CI and Android validation issues remain open.

## Coverage and limits

A fresh scan hashed all 2,507 tracked files and searched the 598 production Kotlin files. Android, Flutter, native code, backend, service scaffolding, scripts, documentation, staging and historical records were included in the inventory. Manual review focused on the marketing journey and selected parent Laravel sources. The app, Flutter and backend trees match the validated build 554 source. This was not a line-by-line review of all files, live telemetry, production databases or physical screens.

**Fresh checks** passed for 77 Flutter tests across 14 files, including 32 Promote cases, 12 Promote PHP tests with 155 assertions and two Cards order API tests with 15 assertions. Targeted JVM and SQL probes uncovered the gaps above. The full Android, native and release suites were not rerun here. See [check details](offline-checks/README.md) for reproduction and limits. Nothing was published, installed, charged or replayed.
