# Development plan • From a creative pitch to a verified result

## First demonstration

Give a reviewer a fictional shoe shop, one verified Artemis listing, a similar-looking second photograph with unknown identity, two known sizes and a brand preference for personal service. The reviewer should be able to follow one complete story with external adapters disabled.

1. Amara initiates a size-check idea, explains its relevance, leaves out the disputed image and provides a genuinely different alternative. The owner can change tone without changing a fact.
2. Promote shows the exact assets, caption, dates, terms, total slots and destination allocation. A six-ad plan with six groups plus TikTok explicitly shows TikTok with zero. The owner can remove a group or change the count and review again. Nothing is silently added.
3. A fake sender returns one verified receipt. A second ambiguous attempt remains held. A simulated “ARTEMIS 42” becomes a size inquiry when it has a clear product match. A late order is a support case. A decline prevents further proactive contact.
4. A single UGX 10,000 payment is observed twice and a UGX 2,000 refund arrives twice. The brief shows one order, UGX 8,000 net, and unknown profit until costs are supplied. Without a verified response link the sale remains unattributed.
5. Opening a second shop shows none of the first shop's customer history, style preferences, orders or pending drafts. Returning to the first shop restores its own context.

Demonstrate the owner-facing creative pitch early while order reconciliation is developed independently. Expand automated execution only after all applicable safeguards pass.

## Proposed Promote experience

| View | Owner sees | Acceptance requirement |
| --- | --- | --- |
| Ideas | One proposed campaign, one alternative, evidence, uncertainty and reasons to wait | Can save, reject or edit with no publishing side effects |
| Brief | Goal, shop, item or service, audience, tone, offer terms, deadline and success measure | Business profile, signed shop and reviewed source revision agree |
| Creative review | Opening frame, proof, caption, reply prompt and variants together | Price and terms agree. The owner can inspect the exact rendition for each destination. |
| Schedule | Per-destination counts including zero, sending phone, dates, exclusions, reasons and next review | Changed content, audience, account, timing or material terms invalidate the old plan |
| Activity | Each planned slot, actual outcome, evidence age, device and required intervention | No missing slot, duplicate credit or replay of uncertain work |
| Results | Verified placements, qualified demand, paid outcomes, refunds, costs, unknowns and next proposal | A shop total and an attributed subset cannot be added together |

Retain the existing catalogue and uploaded-offer paths. Add a separate idea record that references them. An uploaded brand-awareness creative can remain independent of a product. In that case show its chosen measurable outcome and explicitly withhold product revenue claims.

## Engineering sequence

| Stage | Changes | Exit condition |
| --- | --- | --- |
| 1 · Protect the shop | Add failing acceptance fixtures for the audit. Scope dashboards and ledgers. Validate offers, headlines and channel allocation. | Two isolated shops, rejected false discount, correct budget preview and no external action |
| 2 · Let Amara initiate | Extend reviewed business facts with owner-approved examples and constraints. Add proposals, editorial feedback and destination-specific concept history. | A human reviewer can distinguish two brands selling the same item. Stale or revoked evidence blocks reuse. |
| 3 · Understand the answer | Pair every invitation with reply cases. Add support, refusal, unclear and qualified categories. Repair the commercial queue and authorization handoff. | Correctly classify the test set. Only an eligible simulated follow-up can reach the fake sender. |
| 4 · Prove outcomes | In parallel with stages 2–3, integrate order changes, receipt linkage, cost completeness, refunds and exact campaign credit. | First demonstration balances across two devices and survives offline retries. |
| 5 · Explain and learn | Release read-only campaign results, compare ideas offline and run a separately authorized pilot only if requested. | Owner can inspect data quality, commercial result and why the next idea changed. |

The [tickets](tickets.csv) refine the earlier mission. IDs in the “Existing ticket” column refer to its [tracker](../2026-12-27-amara-grow-each-shops-sales/tickets.csv). Build the improvements in the existing modules, with no second posting queue.

## Data needed for a defensible decision

- **Shop and brief.** Verified seller and shop, approved business profile mapping, goal, expiry, voice revision, reviewed sources, product or service ID, variant, stock timestamp, offer terms and permission state. Hold ambiguous seller-only records outside shop totals.
- **Idea and execution.** Immutable idea revision, customer question, supporting facts, creative variation, approval reference, exact asset digest, destination, device, planned slot and existing work key. Store the reason for an omitted destination. A name or caption is insufficient as a join key.
- **Response.** Restricted interaction reference, shop-scoped customer identifier, time, direction, product match, intent, confidence and explicit reply evidence if available. Use a non-personal campaign reference only where the route supports it. A generic product keyword can help route a request but cannot identify its campaign by itself.
- **Transaction.** Stable upstream order, payment, line and adjustment identities, amounts in whole UGX, business event times, observed times and source completeness. Repeated evidence is idempotent. Store corrected facts separately. Tie a verified booking to its own lifecycle. A booking is not proof of collected cash.
- **Privacy.** Keep raw conversations, phone numbers, images and credentials out of cross-device reporting and model prompts. Reuse scoped outbox protections. Check profile revision and model consent before and after generation. Require authority specific to publication. Keep unresolved deliveries held on both phones.

## Scorecard the owner can trust

Pick one primary outcome per client before starting. Use shop-local dates, one predeclared conversion window and the same maturity period for both comparison groups. Show raw counts with ratios and label incomplete periods. For a service shop use qualified briefs, appointments attended and paid engagements as separate measures.

| Owner question | Measure | Guard against |
| --- | --- | --- |
| Did the work run? | Verified unique slots divided by due slots, alongside held, late, missed, failed and uncertain counts | Counting future slots, duplicate device events or uploads as delivery |
| Did it attract useful interest? | Unique qualified opportunities with a supported response link per verified placement, by channel | Calling this a viewer conversion rate, counting support or conflating group sizes |
| Did buyers proceed? | Distinct mature qualified opportunities with a linked paid order divided by mature qualified opportunities | Double-counting messages, including immature leads or dropping unanswered leads |
| Did it make money? | Verified paid amounts less actual reversals and adjustments once, then deduct verified applicable costs for contribution | Treating unknown cost as zero, counting the same discount twice or claiming business-wide profit |
| Did it help the brand? | Owner-approved ideas, revision reasons, repeat openings per audience, service backlog, complaints, opt-outs and returns | Treating approval or views alone as revenue |
| Should we repeat it? | Compare matched periods on the chosen outcome, customer care and available stock | Causal claims from a small sample, different prices or uneven stock |

Count each sale once across direct, influenced and unattributed categories. Give direct credit only with verified action, matching shop, buyer, product and reply or order evidence. Keep weaker documented exposures separate. Unknowns remain visible. Distinguish attributed sales from extra sales caused by advertising.

## Pilot proposal for the first willing shop

**Before any live activity** replay anonymized fixtures offline and compare the last complete periods for which coverage is known. Have the owner rate the two drafts for accuracy, voice, usefulness and willingness to sign their name. If the owner has no baseline, collect it before setting a performance target.

**One question** — Does opening with a size check produce more qualified size requests per verified placement than an ordinary product introduction? Keep the product, price, verified images, reply invitation, approved audience and total cadence constant. Change just the opening. Use comparable time blocks at the existing frequency. Avoid exposing the same audience to extra posts for testing. Record stock changes, holidays and response delays. Separate channels and use stable post IDs for equal-age view comparisons where available.

**Evaluation** — Preselect the minimum useful improvement with the shop, size the comparison from baseline variation and wait for the full purchase and refund window. With inadequate observations, report raw results and uncertainty. Stop and review on a material factual error, consent issue, unresolved delivery, excessive service backlog or an owner-defined safety threshold. Change no audience, budget or schedule automatically.

**Example review, entirely synthetic** — “Six placements were due. Four have proof, one was held and one still needs review. We received three linked size requests. One customer paid UGX 10,000 and received a UGX 2,000 refund. Net sales linked to the campaign were UGX 8,000. I don’t have enough cost or comparison data to judge profitability or lift. Two shoppers asked for an unavailable size. I recommend checking replenishment before running the same offer again.”

## Release boundary

Use the [owner instructions](../AGENTS.md). Test against fake adapters and safe fixtures first. Verify exact headline rendering on TPS450M and OPPO CPH1933 across placements before declaring visual compliance. For a completed verified release, follow the signed in-place upgrade procedure with TPS first and OPPO after TPS health checks. Report device evidence separately. This audit creates no APK or live experiment.
