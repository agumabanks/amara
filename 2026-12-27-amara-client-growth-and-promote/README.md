# Amara mission • Client growth and Promote

27 December 2026 · Kampala · Build 554 baseline · Development in progress

**Amara should bring the owner a good idea before the owner has to write a brief.** Each idea should help a particular buyer decide, sound like this shop, use facts the seller can stand behind and give the owner a way to judge the result.

> **A morning pitch from Amara, using a fictional example**
>
> You asked me to keep the shop’s tone personal. I’d leave the big sale banner out of today’s Artemis post. The question a buyer needs answered is whether their size is here. I’d film one pair turning over in your hand, then ask for the size to check. The second photo looks like a different fastening, so I’ve left it out. If you confirm the size list, I can prepare a second version with the sizes on screen.
>
> I’d judge this by how many people ask for a size we can supply and how many of those inquiries become paid orders. If most requests are for sizes we lack, I’d take you a restock suggestion before proposing another ad.

## What to read

| File | Use it to |
| --- | --- |
| [Implementation log](IMPLEMENTATION-LOG.md) | Check what has changed since the audit and what still needs testing. |
| [Creative playbook](CREATIVE-PLAYBOOK.md) | Review six campaign pitches, examples of distinct voices and how Amara should develop her own ideas. |
| [System audit](AUDIT.md) | See which failures were reproduced, how Promote interacts with the rest of Amara and what to preserve. |
| [Delivery plan](PLAN.md) | Follow the owner experience, engineering order, pilot design and measures of business value. |
| [Development tickets](tickets.csv) | Assign work and verify the acceptance cases against the earlier mission. |
| [Offline checks](offline-checks/README.md) | Reproduce the findings using synthetic data. |

## Three decisions from the original audit

1. **Give Promote an Ideas section.** Let Amara initiate a pitch based on the shop's products, buyer questions, recent work and the owner's creative direction. A pitch can recommend a useful change to a listing or a pause in promotion.
2. **Make every promise reviewable.** Show the source of each claim, exact creative, destinations, omissions and expected replies before activation. In a synthetic test Promote accepted “120% off” into a group caption. Fix this before expanding launch features.
3. **Prove one complete purchase journey.** Amara already knows how to ask customers to send “ARTEMIS” and their size. The original inquiry counter rejected “ARTEMIS 42” and accepted a late-order complaint. Start with that gap, then connect a verified sale and a refund to the same shop.

This plan extends the [first growth mission](../2026-12-27-amara-grow-each-shops-sales/README.md) and [business readiness audit](../docs/audits/2026-12-27-amara-business-readiness.md). Work stays local. These documents grant no permission to contact customers, post, spend, change audiences or replay uncertain deliveries. No app release was produced.
