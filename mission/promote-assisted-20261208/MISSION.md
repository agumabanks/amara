# Amara Promote assisted ad creation

## Seller workflow

From **Promote**, **Create an ad** opens two choices. **Choose photos & videos** builds an editable draft as soon as the seller returns from the picker. **Use a finished ad** takes an existing asset to the boost flow. The seller can provide one brief, see three ideas and review the rendered video.

The local editor supports five scenes, including up to two video scenes. Sellers can replace or reorder a scene, set its crop and focal point, zoom, rotate, trim or split a clip. The four output formats are Story, feed portrait, square and landscape. The 20 existing designs provide headline, CTA, price and brand placement. The assisted layouts add collage and picture in picture, sale stickers grounded in the seller’s details, colour treatment, motion and transitions.

Groq receives the supplied sales brief and the media types, dimensions and durations. It proposes copy and scene choices. The planner checks quoted statements, prices and qualifiers, asset order and edit limits before applying a plan. The full brief remains available for the post caption. The initial local preview and variants also work while the model is unavailable. The square or landscape movie and its portrait Story each require explicit review before the edited campaign can proceed.

## Distribution investigation

Two original TikTok transactions match the Thermal Mini Printer campaign on the OPPO. Slot 1 was verified on December 6 at 20:22:07 UTC and slot 4 at 21:53:24 UTC. The server recorded 2 verified, 1 held and 3 missed out of 6 planned. A separate completed OPPO campaign had 0 verified out of 6, with 3 local claims lacking a verified transaction. The sampled TPS campaign had 0 verified out of 3.

On build 451 the OPPO displayed “0 of 6 live” and “2 of 6 live” on different cards. The exact screen seen by the original reporter is unknown. Build 452 loads receipts independently of current posting destinations, labels each campaign by its verified count and totals the visible campaign history on the phone. The OPPO displayed **Verified posts on this phone · 2** during the hardware check.

The sample gives 2 verified out of 12 planned on the OPPO and 2 out of 15 across the three sampled campaigns. A minimum account posting interval held one slot. Missed windows and the TPS battery hold were recorded. The evidence leaves some misses unexplained. A previous release added charging guidance and a battery admission check. These historical figures measure publication receipts. Reach, orders and a fresh delivery rate require fresh observations of a real campaign. No historical claims were promoted to verified or replayed.

## Rendering and release checks

The server test matrix decoded four actual MP4 exports. A five-photo portrait collage ran for 7.5 seconds at 1080 × 1920. A three-photo feed collage ran for 4.5 seconds at 1080 × 1350. Two images in square picture in picture ran for 3 seconds at 1080 × 1080. The landscape example ran for 1.5 seconds at 1440 × 810. Each carried video and an audio track. During that matrix the encodes took 29.4, 11.0, 4.0 and 2.4 seconds respectively. Further fixtures checked both visible intervals of one split source and moving media with graphics and source audio.

Build 452 was produced from clean commit `999ac12a44b1f4177472a04cf4cdcc9499999b4f`. The tested APK SHA-256 was `ecd5f4b708402d8c2da115b968b36d9254f0c281f6d15d43758883673564b52c` and was verified after installation on the OPPO CPH1933 and the TPS450M. Validation passed 212 Flutter tests, 3,164 Android tests in each of Debug and Release, 11 Promote PHP tests with 148 assertions, and all 5 native sanitizer groups. The production Promote compositor and controller matched the tested source files. The release evidence directory is `/tmp/amara-validation-999ac12a44b1.E4xPSs`.

## Device observations

Build 451 still displayed the editing form and thumbnails at 4.764 seconds after selecting the two shoe photos. A separate preview action was required. Build 452 prepared a composed draft automatically. The OPPO reported 2.289 seconds from the picker action to receiving the artwork, including 1.858 seconds for the preview round trip. The 2.772-second screenshot still lacked the artwork. The 3.320-second screenshot displayed it. These are capture bounds. They are separate from the time a first-time seller needs to understand the screen.

On the OPPO, the brief “Pink Hummel shoes. Glitter finish.” produced the on-device response **Three ideas from your details**. The square variant and the portrait review use the same seller photos. On the TPS, an injected finger touch on the real Android file picker returned the exact selected MP4 on build 451. A generic shell tap had failed in earlier tests. TPS build 452 installed successfully before its wireless debugging connection became unavailable. Owner power had been switched off on that device before these tests.

Two more OPPO build 452 selections of the same photos reached draft state after 1.011 and 0.974 seconds. The first captured frame showing the ad in those runs was at 2.244 and 2.147 seconds. When the automated picker missed its selection menu, the test was restarted. Runs without a confirmed selection are excluded from timing.

The OPPO played the square review. Declining the first portrait review kept launch blocked and retained the square approval. Accepting the separate Story review then enabled the boost control. Both approved review files decoded from start to finish with video and audio. The private square and Story review files have SHA-256 `6f69b3d635acca938b74deee3459ec5a7a8e6c3a84119901e4e0027203ab4f83` and `9a123478937a6eebf83cb3def85ec4901f8a0b33eca42f29f805b9cc98cb51a9`.

The square example had a clear product headline and aligned CTA. The supporting line repeated the product name. In the Story example, subdivision of a narrow product column made the two photos unnecessarily small. This physical export prompted the wider-frame and supporting-copy fixes in build 454. In a tall two-photo collage using portrait family 0, the revised geometry gives each tile 324 logical pixels of width. The prior tiles were 160 logical pixels each. The final review continues to encode from the full-size source media and graphics.

The OPPO also split one MP4 into two independently editable scenes, applied fill framing to the second scene, replaced it and opened a completed MP4 through the ready-made route. This enabled the boost action immediately. The shop library displayed 0.0 MB used of 2.00 GB. The catalogue campaign editor opened from **New boost**. Testers dismissed the flows before campaign creation. The three stored campaigns and twelve slots matched their before-test rows exactly after these checks. Original inspection and screen settings were verified.

## Build 454 release

The tested revision is `a1b05eed5e505508db117311e4c69133a95c709d`, tree `60888242a91f885c17a3ef8fa90c34a07ca26311`. Build 454 passed 212 Flutter tests and 3,166 Android tests per variant in Debug and Release, with zero failures, errors or skips. The Promote backend passed 11 tests with 148 assertions. All five native sanitizer groups passed. The exported release manifest, APK, certificate and Android test counts are in `/tmp/amara-validation-a1b05eed5e50.AzSbhk/`.

The OPPO CPH1933 received the tested APK and its installed SHA-256 matched `5a4a9195377c7c8ed946f1ff37eb42a07e0b643bdcc790b8879c9daab5de823e`. The app version code was verified after installation. The TPS450M’s last verified installation is build 452. Both saved wireless ADB endpoints subsequently refused connections and the forwarded bridge discovered no devices. The first 454 OPPO test stopped while waiting for device health, before entering the editor. Physical 454 render timing and on-phone approval of the revised composition are pending.

Code paths for continuation include the uploaded-offer sheet in Flutter, OfferDesigner, OfferStudioGeometry, PromoteAdPlanner and BackendSync in Android, and the Laravel PromoteStudioComposition service. Build 454 keeps the backend interface deployed with build 452.

## Visual check of the revised release

A separate private fixture exercised the Android renderer from the release source using native graphics on Robolectric API 35. It used the same two shoe photos and product brief, an explicitly selected collage template and a 2.5-second pace per photo. The production composition code encoded the poster and graphics for each scene. The fixture supplied its edit decisions locally. Groq participation and physical approval were measured separately on build 452.

The four resulting five-second MP4s decoded end to end. Each carried a video and audio stream. The square was 1080 × 1080, the Story 1080 × 1920, feed 1080 × 1350 and landscape 1440 × 810. The sampled frames show the product headline once, the feature “Glitter finish.” and the call to action “Ask for details”. The revised Story puts the two photos across its upper section. The headline, detail and CTA below share a left edge. These private examples were never submitted to a social platform.

The four shareable examples and a side-by-side image are in `/mnt/data/Amara-Promote-454-*`. The dedicated fixture, rendered layers, decoded frames, OCR and hashes are retained in `/tmp/promote-ai454/fixture/`. The prior actual on-phone approved 452 examples remain in `/mnt/data/Amara-Promote-452-*`.

## Open acceptance checks

- Measure picker confirmation to the first visibly composed frame on the installed 454 OPPO. Verify the three-second identification target separately with first-time sellers. A first-preview callback measures a different event from the first visible frame.
- Install the exact tested build on the reconnected TPS, verify its hash and test the scratch and finished-ad routes. Preserve the owner’s current power setting. Device QA fixture directories and temporary tap helpers can be cleaned after the device tests.
- Observe verified delivery on a fresh owner-selected campaign to measure the current rate. Keep ambiguous publication outcomes in their recorded state. The earlier, completed campaign’s real posts already have evidence.
- Background removal needs the service contract and authenticated server configuration. The supplied models endpoint returned HTTP 401 and the declared README is absent on this host. Speech-timed captions, arbitrary overlay positioning and timing, and recovery of unfinished drafts across process death remain open.
