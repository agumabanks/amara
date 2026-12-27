# Amara mission • Grow each shop's sales

**27 December 2026 · Kampala · Planned · Starting from build 554 on `main`**

Give each shop a digital marketing manager, sales representative and business strategist. Amara should know the shop's products, recognize customer needs, recommend what to promote, help buyers complete purchases and show the owner what worked.

Every morning the owner should be able to ask **“What should we do today, and why?”** Every evening Amara should answer **“What sold, what did you do, what remains uncertain and what needs my decision?”**

[Development tickets](tickets.csv) · [Business readiness audit](../docs/audits/2026-12-27-amara-business-readiness.md) · [Owner instructions](../AGENTS.md)

## First milestone

Follow one order all the way from Soko to the owner's daily report. Start with synthetic data. A pending order earns no revenue. When payment is verified, two phones observing the same order and a later retry must still produce one sale. A refund must reduce net sales exactly once. An unrelated customer question must earn no marketing credit.

This milestone addresses the audit findings on duplicate sales, disconnected orders and weak attribution. Complete it before using revenue to select campaigns or claim sales growth.

## What Amara needs to understand

| Capability | Question Amara must answer for the current shop |
| --- | --- |
| Business intelligence | What does the owner want to achieve, and what are the shop's hours, prices, terms, budget and permissions? |
| Product intelligence | What sells fastest, earns the most profit, sits unsold, runs out or gets bought together? |
| Customer intelligence | What are people requesting, what objections do they raise and where do they leave the purchase process? |
| Marketing intelligence | Which eligible product, channel, audience and time best fit today's goal? |
| Creative intelligence | Which accurate product story, visual and call to action could answer the buyer's question? |
| Sales intelligence | Which customer needs an answer, an authorized follow-up or help from the owner? |
| Performance intelligence | Which activity led to verified inquiries, purchases and repeat business? How strong is the evidence? |
| Operations management | Which phone owns each action, what was verified and what is waiting for review? |

Keep each shop's goals, catalogue, customers, consent, campaigns, results and recommendations separate. A shoe shop may need size availability, a restaurant may need meal times, a furniture store may need dimensions and delivery terms, and a software company may need demo bookings. Learn from that business's own evidence. Ask the owner when a material fact is missing.

## Daily operating cycle

1. **Morning review.** Check shop identity, device health, inventory freshness, prices, paid orders, refunds, delivery issues, open leads and unresolved work. Distinguish missing or stale data from confirmed zero activity.
2. **Plan.** Rank all eligible opportunities before applying budget and contact limits. Show the top recommendations, the evidence behind each, expected benefit, uncertainty and any required owner decision.
3. **Prepare.** Draft channel-specific campaigns and replies. Verify the product, price, image, variant, recipient, permissions and current stock before any authorized action.
4. **Serve customers.** Answer questions, track purchase intent, record objections and hand difficult decisions to the owner. Stop on withdrawal of consent, owner takeover, changed identity or unresolved prior delivery.
5. **Reconcile.** Link each action to its exact destination and receipt. Match inquiries, orders, payments, cancellations and refunds without counting the same transaction twice.
6. **Report and learn.** Give the owner a concise evening briefing. Compare outcomes with prior comparable periods, record uncertainties and recommend tomorrow's changes.

## Marketing playbook

| Evidence | Recommended response |
| --- | --- |
| A product sells frequently | Confirm stock and margin before recommending further promotion. |
| Many inquiries lead to few purchases | Examine size, availability, pricing, delivery and customer objections before increasing promotion. |
| A product attracts little attention | Try a different opening, demonstration, photograph or explanation. |
| Stock has remained unsold for weeks | Propose a clearance campaign with the margin impact for owner review. |
| Customers repeatedly request a missing item | Count distinct requests by variant and recommend a restock quantity with supporting evidence. |
| Products are frequently purchased together | Propose a bundle after checking availability and costs. |
| A campaign performs poorly | Check delivery proof first, then compare the creative, offer, timing and conversion rate. |

### Give each channel a purpose

| Channel | Role | What to measure |
| --- | --- | --- |
| WhatsApp Status | Daily product discovery and purchase inquiries | Verified placements, qualified replies and attributed orders |
| WhatsApp Groups | Relevant offers in approved groups | Destination receipts, inquiries, complaints and opt-outs |
| TikTok | Demonstrations, discovery and product stories | Views per verified post where available, inquiries and linked orders |
| Facebook | Product education, trust and community engagement | Qualified questions and linked purchases |
| YouTube Shorts | Searchable explanations and demonstrations | Discovery over time and qualified inquiries |
| Soko 24 | Accurate listings and purchase completion | Listing engagement where available, paid orders and refunds |

These are intended channel roles. Check actual integration support and owner authorization for each shop. Unsupported actions stay in the proposal stage.

### Turn one product into several useful stories

For one pair of shoes, prepare six possible concepts. Show the whole product in a premium showcase, explain available sizes, demonstrate styling, show material and finishing up close, compare verified alternatives, or lead with the confirmed price. Pick the concept that addresses a real customer question. Capture the product, creative revision, channel and outcome so Amara can learn which approach helped.

Use the same verified item and variant throughout. Keep the full catalogue title. Fit ad headlines to two lines at most using actual rendered widths and real 900 weight by default or 800 for legibility. Shorten verbose copy safely before shrinking. Preserve identifying terms. Reject clipping, overlap and unverified claims. Check posters, motion frames, previews and exports with long titles, explicit breaks and unbroken words across templates, channels and aspect ratios on both registered phones.

## Turn inquiries into purchases

**New inquiry → Qualified customer → Product selected → Price discussed → Order initiated → Payment confirmed → Delivery completed → Repeat customer**

Record the supporting event, time, next action and reason for each stage. Support cancellation, refund, decline, loss and owner handoff. A buyer can skip stages. Never infer payment from a conversation or delivery from a send attempt.

### Example conversation

The following example assumes verified stock, price and delivery options.

> **Customer** — Do you have size 42?
> **Amara** — Yes, size 42 is available in black and brown. Which colour would you prefer?
> **Customer** — Black. How much?
> **Amara** — UGX 85,000. Would you like me to help you arrange delivery?

Remember the requested size and colour within the correct shop and customer conversation. If the buyer stops responding, check product-specific consent, quiet hours, frequency limits, prior delivery and owner activity before considering a follow-up. Leave uncertain cases for review.

When 30 qualified inquiries produce only two purchases, identify where the other 28 stand. Separate open conversations, missing sizes, delivery concerns, price objections and unknown reasons. Recommend a remedy supported by the evidence. Never classify silence as a confirmed objection.

## Measure progress and improve decisions

**Observe → identify an opportunity → plan → create → engage → verify → measure → improve.**

Use the owner's timezone and consistent reporting windows. Establish a baseline for each shop before setting growth targets with the owner.

| Measure | Counting rule |
| --- | --- |
| Verified net sales | Count each eligible paid sale once. Apply cancellations and refunds once. Reconcile owner entries, orders and payment records. |
| Profit | Deduct known product and operating costs, including campaign spend and fees, without deducting refunds twice. Show unknown when required costs are missing. |
| Inquiry conversion | Divide distinct qualified opportunities that became verified purchases by distinct qualified opportunities in the same cohort and declared conversion window. |
| Marketing contribution | Separate direct, influenced and unattributed sales. Require a matching shop, customer, product and verified action for direct credit. Keep ambiguous sales unattributed. |
| Repeat business | Track returning buyers among identifiable buyers with verified purchases in the period. State how much buyer history is available. |
| Delivery and customer safety | Report verified, failed, held, missed, uncertain and pending slots. Flag overdue proof within pending. Track complaints and opt-outs against verified exposure. |

Compare posting times, creative styles, products that bring in new buyers, channel profitability, common objections, responses and seasonal patterns. Change one factor at a time where possible. Record sample size, observation window and missing data. Compare against a simple baseline offline first. No winner should be declared from insufficient evidence or a low complaint rate alone.

## Example evening briefing

*Illustrative figures for a shoe shop. These are sample outputs, not business records.*

> **Today's business report**
> 38 customer inquiries · 12 confirmed orders · UGX 1,450,000 verified sales
> 7 customers awaiting decisions · 3 delivery issues requiring attention
>
> **What I learned**
> Black sneakers drew the most inquiries. Four customers asked for size 43, which is currently unavailable.
>
> **Tomorrow's recommendations**
> Feature the available white sneakers, review five eligible follow-ups, improve two listings and consider restocking size 43.
>
> **Owner decision**
> Three customers requested bulk discounts. What discount, if any, may I offer?

Each live briefing should include the shop, period, data freshness, supporting evidence links, verified work per phone and unresolved holds. Use restricted references instead of exposing private message text.

## Development order

| Phase | Deliverable | Completion test |
| --- | --- | --- |
| 1 · Sales and revenue accuracy | Stable shop-specific sales ledger, Soko integration and consistent reports | One order across two devices, a retry and a refund reconcile exactly. |
| 2 · Customer relationships | Evidence-backed sales pipeline and safe follow-ups | One eligible case reaches a fake sender once. Every blocked case has an accurate reason and no send. |
| 3 · Product intelligence | Demand, stock, profitability and lost-opportunity analysis | Explain best sellers, unavailable variants and unknown costs from fixtures for two isolated shops. |
| 4 · Campaign planning | Ranked, channel-specific recommendations and reliable receipt tracking | Input order does not change the best choice. Every scheduled slot is accounted for. |
| 5 · Creative optimization | Accurate variants and evidence-based comparisons | All render checks pass. Insufficient evidence produces no winning claim. |
| 6 · Supervised business management | Daily plans, independent device health, owner briefing and bounded automation | The owner can trace every total, recommendation, verified action and hold to its supporting evidence. |

Track work in [tickets.csv](tickets.csv). Record a test result or redacted evidence reference before marking a ticket complete. Evaluate actual business improvement separately from engineering completion.

## Operating boundaries

- This mission authorizes planning only. It grants no permission to contact customers, publish, spend, change audiences, replay uncertain deliveries or alter shop terms. Keep existing posting safeguards and Android consent requirements.
- Use synthetic or appropriately redacted fixtures for development. Keep credentials, private messages and customer identifiers out of reports and Git.
- Follow the [owner's release instructions](../AGENTS.md) for completed, verified development releases. Install the exact signed APK in place only when idle, TPS450M first and OPPO CPH1933 after TPS health checks. Verify and report each phone separately. Never uninstall, wipe data, downgrade or install experiments.
