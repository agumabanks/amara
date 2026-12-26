# Amara Promote audit, 8 December 2026

## Physical acceptance on build 455

Both phones reported the same installed APK hash as the validated release. The OPPO started the session on 454 and the TPS on 452.

| Device | Observed in the app |
| --- | --- |
| OPPO CPH1933 | The Promote overview showed **2 verified posts**. Two photos opened an editable draft. The local planner kept the ad editable when AI was unavailable. The saved scratch draft reopened. The phone played a square movie and a separate Story movie. Declining the Story kept launch blocked until the Story was also approved. Both five-second MP4s decoded fully at 1080 × 1080 and 1080 × 1920. |
| TPS450M | The current shop opened the empty Promote overview. Its saved historical campaign belongs to a different verified shop. Android’s Downloads document provider failed during testing. The system Images provider opened the exact test photo. The finished-ad path reached **Start boost**, saved the supplied ad, and restored it from the draft list. |

On the TPS, cancelling a replacement retained the original ad. A change from six to three hours persisted after a second save and reopen.

The TPS also opened a scratch draft from the selected photo and displayed the composed preview and **Review ad**. In this single-photo run the artwork was first visible at 4.223 seconds and the previous 3.315-second sample still had a blank preview. The app logged receipt at 2.497 seconds. The advanced editor applied a square canvas and returned to the draft.

After the final two-photo selection on the OPPO, the first screenshots showing the product artwork were at **4.218, 2.797 and 1.534 seconds**. These are upper bounds from sampled frames. In the first run the screen still showed a spinner at 3.315 seconds. The application logged receipt of the preview bytes at 3.318, 1.516 and 0.948 seconds respectively. First-time seller comprehension and time spent choosing the photos require separate measurement.

Both test drafts were deleted through the app and the test media was removed. The OPPO retained all three campaign rows and 12 slot rows. The TPS retained its one campaign row and three slot rows. The before-and-after values matched for every campaign and slot. The OPPO owner switch remained on, the TPS switch remained off, both inspection holds ended, and both screen timeouts retained their original ten-minute setting. No boost was launched during the tests.

## What the seller will see

- A failed first preview offers **Retry preview**. A clip with unreadable metadata offers **Check clips again**. A clip shorter than the encoder minimum can be replaced before review.
- Scratch and finished ads now offer **Save draft & close**. Reopening **Promote → Create an ad** lists the shop’s saved drafts on that phone. Text, source references, scene order, framing and trim choices are retained. The next session requires a fresh review for composed ads. Saving a draft creates zero postings.
- Applying the picture-in-picture idea selects design 8 and opens the ten-design picker at design 8. Replacing a photo with another copy of a clip gives each scene a separate trim. Resetting framing preserves the current trim.
- Active campaigns show **Ad due now** while a slot is open. Paused boosts with no remaining unclaimed window explain why a new boost is needed. Admission uses forecast claim times for quiet hours, overlap and the TikTok calendar-day cap. The final publication check enforces the campaign end for catalogue and uploaded ads.
- The campaign list, catalogue cache and status controls use the verified shop. Legacy history requires matching original evidence. The owner’s global stop remains available. Expired shop verification clears the previous shop’s rows and offers a retry.

## Functional coverage

The following matrix combines automated tests, selected physical checks above and media decoding. Each phone exercised the paths identified in the physical acceptance section.

| Area | Checks exercised |
| --- | --- |
| Catalogue boosts | Eligible catalogue items, WhatsApp group and TikTok target selection, supporting items, cadence, discounts, bounded widgets, rapid double-tap, save, confirm start, pause, resume, stop and expiry |
| AI-assisted creation | Local initial idea, slow AI, stale result during review, three variants, exact seller facts, qualified price/sticker wording, asset order and fallback |
| Manual creative controls | Ready-made ad, photos and clips, per-scene replacement, midpoint split, reorder, trim, crop, fit/fill, focal position, zoom, rotation, logo, alignment, canvas, duration, collage and picture-in-picture |
| Review and storage | Edit invalidation, separate portrait approval for other canvases, decline and retry, shop-scoped local recipes, reopen and delete, saved offer copies, per-shop quota, retries and concurrent uploads |
| Template and export | Twenty designs across four canvases, template geometry, text/hero separation, overlays above moving footage, real MP4 encoding and decoding, two trimmed video sources and three still scenes at once |
| Schedule and owner controls | Current and future slots, window boundaries, cooldown, existing reservations, device power, battery, quiet hours, daily cap, overlap, no burst catch-up, owner stop, late callbacks and duplicate suppression |
| Distribution and history | Uploaded-offer rendition selection for WhatsApp groups, WhatsApp Status, TikTok, Instagram and YouTube, per-slot evidence, held/uncertain/missed versus verified, separate scoped progress sync, ingestion, backend console and heartbeat |
| Accessibility | At 320 × 568 logical pixels with 180% text the creation, PiP variant, advanced preview and review actions remained reachable. Existing tests also exercise campaign controls at large text. |

## Publication evidence

I ran the build 455 native progress calculation on the saved timestamps and slot outcomes from both phones, then checked the results against the server’s current progress records. On the first completed OPPO campaign, separate original TikTok transactions match two verified slots out of six. The other four slots comprise three missed windows and one account posting-interval hold. The second OPPO campaign has three missed slots and three claims without final publication proof. TPS has three missed slots. Together these are **2 verified of 15 planned** across three completed campaigns. The earlier TPS battery hold is documented. The available evidence does not establish a cause for every miss.

The server still reports the two verified posts on the first OPPO campaign. Its stored snapshot for the second OPPO campaign records zero verified and three missed, with zero marked uncertain. The phone’s completed-campaign display classifies its three unfinished claims as uncertain. The existing owner-triggered **Sync progress** can refresh a scoped snapshot. This audit used read-only evidence and did not publish, replay, or retroactively change outcomes.


## Rendering defect and repair

A five-scene portrait collage containing three stills and two trimmed clips timed out at the renderer’s 120-second limit. Repeating only the decoded stills also timed out. The deployed compositor now renders each scene independently, uses lossless intermediate video and audio, then joins the scenes with the selected transitions. Each multi-scene request shares one 120-second encoding budget.

The original 60-second fixture completed in 104.11 seconds on the revised renderer while other tests were running. Full decoding confirmed 1,440 frames at 1080 × 1920 and 60 seconds of AAC audio. Samples from both primary clips contained sound. The opening and closing photo scenes contained silence. A new permanent integration test checks the final-scene sticker, audible clip, full duration and rejection of an overlong version.

| Canvas | Five-scene export | Encoding time | Similarity with previous compositor |
| --- | --- | ---: | ---: |
| Portrait | 1080 × 1920, 7.5 s, 180 frames | 14.64 s | 0.999558 |
| Square | 1080 × 1080, 7.5 s, 180 frames | 10.76 s | 0.998790 |
| Feed | 1080 × 1350, 7.5 s, 180 frames | 8.16 s | 0.999938 |
| Landscape | 1440 × 810, 7.5 s, 180 frames | 9.29 s | 0.998419 |

Similarity is SSIM measured on four sampled frames per second scaled to 360 pixels wide. All four full-resolution movies decoded through the end with audible audio. The tests covered wipe, dissolve, slide and cut along with different filters and arrangements. An additional 3840 × 2160 HEVC source had a 90° display matrix and no source audio. Its trimmed H.264 review preserved the vertical colour order and produced one second of silent AAC. The separate five-second shoe-ad examples reused the previous native artwork layers and the updated production compositor. The exported headline, feature line and call to action were readable on all four formats.

## Release evidence

- Build **455** (0.10.434), mobile source `f4c4545f1b011a93a85727e44eba9e373409efd0`. Tested APK SHA-256 `37b0105ea583481362afe5a3062a40076b01c1630b74262b8d53582cf61308f3`. The independent server-only commit is `6a53db14981b376eac24aae75bc386b8a69e340b`. Its deployed compositor matches the tested file byte for byte.
- **Flutter** passed 222 tests, including 31 in the Promote screen suite. Static analysis passed.
- **Android debug** passed 3,171 tests, including 68 in 11 Promote-specific suites.
- **Android release** passed 3,171 tests, including 68 in 11 Promote-specific suites.
- **Server tests** passed 12 Promote cases with 155 assertions on the final renderer and 71 Cards integration cases with 486 assertions covering ingestion, console, devices and heartbeat. The APK validation also passed its backend, learning, native and publication-boundary checks.
- The release manifest, DEX and dependency hashes, toolchain, certificate and tested APK are in `/tmp/amara-validation-f4c4545f1b01.xuyzHQ`. Detailed media and receipt evidence is in `/tmp/promote-audit455`.

## Remaining gaps

- Fresh live delivery on the five supported destinations, reach, and sales conversion remain unmeasured. Three historical claims on the OPPO lack final proof. The server’s last snapshot for that campaign still omits those uncertain claims.
- Visible artwork met the three-second target in two of three OPPO runs and missed it in the single TPS run. This build exercised the local AI fallback. A successful live Groq plan on this build remains unverified.
- Android’s external-storage document provider failed on the TPS. Its Images provider worked for the test photo. Owner power was off on the TPS throughout.
- The supplied background-removal models and image upload endpoints returned HTTP 401 and reported a missing or invalid API key. The first failed upload used a shoe photo from the previous test fixture. A repeat with a synthetic image also returned 401. The referenced service directory is absent from the checkout host. A separate unauthenticated request to the Cards production library also returned HTTP 401.
- Drafts recover the last explicit save. Reopening media after permission is revoked requires choosing the asset again. Timed speech captions, a free-positioned overlay timeline, voice-over and music editing remain open.
- One 60-second render finished within the deadline under the tested host load. Other device, codec, and network combinations can differ.

## Next acceptance checks

1. Measure the first frame that actually shows the selected product on both devices after a fresh start and on repeat visits. Track picker navigation separately and have a first-time seller identify the product, offer and next action within three seconds.
2. For the template review, compare the same product and seller brief across the four exports. Check title and CTA legibility at phone size, alignment, and placement over a platform overlay. The sample Story has a consistent left edge for the headline, feature and CTA. “Ask for details” is readable, but does not name a purchase route. A seller-supplied ordering method would make the CTA more specific.
3. Exercise a successful live planner response and its offline fallback with the same seller facts. Check that prices, discounts and claims remain traceable to those facts.
4. Measure delivery improvement on a newly authorized campaign with an identified ad, destination and posting window. Compare each planned slot with the phone's final receipt and server-side count. Preserve existing uncertain outcomes.

## Files

[Story](sandbox:/mnt/data/Amara-Promote-455-portrait.mp4), [Square](sandbox:/mnt/data/Amara-Promote-455-square.mp4), [Feed](sandbox:/mnt/data/Amara-Promote-455-feed.mp4), [Landscape](sandbox:/mnt/data/Amara-Promote-455-landscape.mp4)

[Download build 455](sandbox:/mnt/data/Amara-Promote-455.apk)
