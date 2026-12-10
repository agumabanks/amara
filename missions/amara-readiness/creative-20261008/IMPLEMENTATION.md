# Sales-message restoration

The implementation follows [the design brief](BRIEF.md), informed by [the posted screenshots and retained September artwork](EVIDENCE.md).

## Changes

- A shared offer composition uses a bold complete headline, contained catalogue photo, price and a high-contrast contact/shop panel. Videos keep these elements visible from opening to closing. Relevant short catalogue details remain visible when available. Light and dark treatments retain the existing palette.
- Valid service catalogue images are displayed and labelled as catalogue images. They are not described as client results. The explicitly reviewed conflicting chef-coat image remains excluded. Missing images remain a preparation prerequisite and are counted explicitly.
- WhatsApp keeps square artwork. Portrait content leaves room for the native right-hand action rail and lower captions. All layouts show the shop name with `soko24.co → Find this shop`; the approved public WhatsApp contact is included when available.
- Fresh creatives use `amara-creative-v10` and `amara-motion-v9`. Prior video renderer versions remain available for historical replay. Saved publication files and uncertain receipts are not rewritten.
- Product/service selection no longer forces alternation. Unseen eligible offerings retain priority, recent exposure prevents excessive repetition, and configured relevance/exclusion and evidenced-demand rules remain. Default category exposure therefore follows the eligible catalogue over a complete cycle, rather than forcing a half-products/half-services split.
- Preparation logs now count products and services separately: total, eligible, out of stock, missing image and invalid media/route. Empty/ineligible TikTok catalogues skip without dispatch.
- Shorts proposals select the newest pending source for the same shop and current artwork version. This addresses the mismatch between FIFO backlog and the export reader's recent-profile search. Held, uncertain, verified, retired and other-shop rows retain their protections.

## Evidence limits and remaining work

The retained Shorts snapshot contains 44 historically verified, 9 uncertain, 170 held and 239 pending sources. Of the holds, 132 say the queued ad was not found among recent profile posts. Those totals are historical, not new successful uploads. Native YouTube import/channel/details/upload acceptance is separate from rendering and selection tests. The 500-row retained-store limit remains a long-run capacity issue.

The owner reports earlier incoming calls. No reliable per-creative call attribution or controlled conversion comparison is available. The screenshots demonstrate communication defects; deployment cannot by itself prove better sales.

## Validation

Build **190 / 0.10.177** installed by replacement. Installed SHA-256 matches the frozen artifact: `cc70239e6674b07c2bee9356da528911c2f9de29d17ed991776e43cccdedbd9b`. The existing signing certificate is unchanged. [Build provenance](validation190.json) includes 764 frozen source files.

**1,795 Android tests passed**, zero failures/errors/skips; **59 Flutter tests passed**. Debug assembly and release Kotlin compilation passed. Existing deprecation/type warnings remain. Coverage includes full catalogue rotations for 80% services, 20% services, product-only, service-only, and empty catalogues; missing-image exclusion reporting; current-version, shop-bound recent Shorts selection; image/CTA persistence across video beats; and long-title square/portrait rendering.

The Oppo hardware encoder produced **720×1280, 12 seconds, 288 frames**, using three retained catalogue photos, in 12.6 seconds. No external dispatch occurred. [Native result](native-render190.json), [video](previews/portrait-video.mp4), and [visual comparison](comparison.html) are retained. Static examples: [WhatsApp square](previews/whatsapp-square.jpg), [chat preview](previews/whatsapp-chat-preview.jpg), [portrait](previews/portrait-offer.jpg). These are renderer previews, not new published posts or sales results. The retained ink-pad gallery includes different examples, including black ink bottles in its third photograph; catalogue image/variant consistency still needs seller review. No catalogue facts or photos were edited to disguise that issue.

[Preservation checks](preservation190.json) confirm all 342 uncertain receipt rows, 427 contact permission records, two posting configurations, and 275 original scheduled slot times survived unchanged. Owner power, creative hold and posting schedule preferences are unchanged. All three copied databases passed integrity checks.

Before installation, Android reported Accessibility as crashed; the retained crash buffer did not establish a Java exception. Replacement restored the service binding. Final permission observations are recorded in the device certificate; this is distinct from publication acceptance.


[Final device certificate](device190.json): Accessibility enabled/bound and not crashed; overlay, notification listener, battery exemption and foreground AgentService passed. Normal runtime resumed with owner power on. The helper reported zero matching scheduled jobs, so background job scheduling is not independently certified by that count. Group owner configuration fields are compared separately from runtime counters. No test publication was made.
