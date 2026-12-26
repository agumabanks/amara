# Ad Studio 360 / release and device acceptance

Current status: build475 passed the complete release gate and is installed on the OPPO CPH1933. The installed APK hash, retained UID, owner controls and saved Studio preferences were verified. Physical UI/video acceptance is pending: the phone entered charging-only mode after installation, and its normal boot/USB availability must return before testing can continue. Earlier records below are historical.

## Exact tested artifact

- Canonical source: `/var/www/cards.sanaa.ug/amara-canonical`.
- Build **470 / 0.10.449**; tested debug APK, with both Debug and Release unit suites executed.
- Source commit: `ae3bcbe98c3e6f4d120a7aab7008856f94069ea3`.
- Source tree: `3678d092e51bcb861904bb2472f38be63fb65ca4`.
- APK SHA-256: `1ad4c910a758549325a445f350c6c92511daba29ce689ec216286cc215e7b524`.
- Certificate SHA-256: `83a1760330649b8de634583dde0a3ec853751fcdddea41fbf2cf026315960729`, matching the known467 artifact.
- Exact tested copy: `/mnt/data/Amara-Studio-470.apk`, copied and hashed without rebuilding. **Not installed.** Package/version were checked with aapt.
- Gate: `/tmp/amara-validation-ae3bcbe98c3e.d1fdvT`, exit0. Artifact manifest records tracked-source hashes, dependency-lock hash, DEX hashes and ABIs; the review includes `release-artifact.json` and `validation-summary.json`.

## Completed checks

| Check | Result |
| --- | --- |
| Flutter analysis and complete suite | Analysis passed;241 tests passed, zero failures/skips. |
| Android Debug |3,236 passed; zero failures, errors or skips. |
| Android Release |3,236 passed; zero failures, errors or skips. |
| Publication backend |23 tests /293 assertions passed. |
| Learning backend |5 tests /28 assertions passed. |
| Promote backend |12 tests /155 assertions passed. |
| Native sanitizer groups |5 passed, address/undefined sanitizers; zero failures. |
| Side-effect boundary, evidence redaction, negative fixture |Passed. |
| Package, version and signing/artifact identity |Passed. |

No known failures were waived. The existing generated-ProGuard/watcher warning also appears in build467; the final gate exited zero. No required source file or regression assertion was removed to obtain acceptance.

A source6921f9a preflight passed48 focused native tests and rendered five genuine offers before the final source polish. Final sourceae3bcbe adds service enquiry copy and the full backpack identity; the complete470 gate repeats the five-offer render matrix in BOTH variants. The three Doctor square JPEGs are byte-identical to the native inputs in the reviewed Studio widget captures, so those captures remain representative without repeating an unchanged widget test.

Original IDs/defaults, saved choices, scope isolation and stable rotation retain regression coverage. New designs are optional. Previewing disabled templates or staged options does not save settings. Local playback uses a separate bounded preview cache and read-only viewer grant, without queue or publication-binding writes. Word-boundary, tall-photo area and gym-front opening/close regressions exercise the defects found in actual artwork.

## Rejected attempts retained

- Early focused source checks passed21 tests. A wider42-test run exposed a long video-name containment failure; measured identity space repaired it. A later intermediate run had two new guards fail against stale compiled main classes; both guards pass in the final fresh suites. A terminal exit143 produced no test result.
- A release wrapper stopped in dependency preparation because its transient environment lacked normal SDK/cache context. Another source18f22ce run was intentionally stopped before accepting an APK to add the inspected goggles crop.
- Candidate468 passed its gate but the real goggles export exposed rejection of the verified four-word name before scene selection. The new Sanaa factory now carries complete catalogue identity. The first export command also contained a test-filter typo; it matched no tests and was corrected externally.
- Candidate469 passed its gate and nine normal-speed muted MP4 checks, yet actual visual review rejected an internal word break in Swimming. Whole-word fitting and its native line-boundary regression repair that defect in470. Tall-source compositions and the reviewed gym-bag front view were also refined before acceptance.
- Candidates468/469 were never installed and are superseded. Their logs and images remain outside Git as rejected review evidence.

## Physical and publishing limits

Review MP4s encode native Canvas/Skia frames on the VPS with FFmpeg. They do not prove OPPO hardware MediaCodec performance. Widget captures run production widgets with a mock read-only bridge; the pause state is sample data. They are not screenshots of an installed470 app.

The separate portrait JPEG is inspectable artwork. Existing TikTok posting/cover-selection behaviour remains in place; no independent cover uploader or automatic portrait-cover application is added. Profile/search/action-rail/expanded-caption boards simulate the earlier measured OPPO geometry. Candidate UI, viewer intents, hardware encoding and actual platform overlays still need device acceptance after approved installation.

Read-only checks at13:49UTC verified both phones on467, Owner On, publication unpaused, inspection false, awake and charging (OPPO45%, TPS70%). OPPO group work was still waiting behind repeatedly unverified old incoming replies; TPS retained two uncertain holds and one admin-only denied group. No owner switch, group permission, receipt or posting request was changed by these edits or diagnostics. No APK installation, forced retry, live publication or client-service restart was performed by this task. The Studio candidate does not repair group posting. The older `Sanaa-Agent` checkout’s unrelated work was preserved.

## Final media inspection

All15 final MP4s (five verified offers × three Sanaa directions) decoded fully: H.264,720×1280,24fps,192frames,8seconds, no audio. Each played muted at1× in Chromium with13 timed samples. Timed playback sheets were inspected together for all15: genuine second views/context, the Doctor stethoscope loop, complete Swimming wording, preserved backpack print and a stable product/offer close. The final offer holds for four seconds; comparisons at4.25s and7.75s differ by less than0.007 mean pixel values out of255 after encoding.

Fourteen browser playbacks reported zero dropped frames; goggles Discovery reported two on the VPS browser. All15 files decode successfully; this is not a hardware performance claim. Measured platform overlays, mixed-product crops and separate portrait covers remain simulations pending physical acceptance. Detailed timing/decode evidence and timed filmstrips are included in the review bundle. No sound rights are required for these silent exports.


## Build473 / approved OPPO installation

The owner explicitly requested installation on the connected OPPO on 10 December2026. Build **473 /0.10.452** updates its prior467 installation in place. The tested artifact was reconstructed through a bounded binary transfer, with its complete hash checked before installation and again against the installed package. The APK was neither rebuilt nor resigned for transfer.

- Tested canonical source: `2ab1bff8238ad2d968f06b7f707fa735b2442e0e`; tree `7663f5af4fa9c14b8b0161f0b3baa27ec7491300`.
- APK SHA-256: `d807abf6356a85887bd12b9fae4c352d1330d8e6380d2b583153274de563f884`.
- Signing certificate SHA-256: `83a1760330649b8de634583dde0a3ec853751fcdddea41fbf2cf026315960729`, matching the retained467 APK and its independently verified installed hash.
- Full gate: `/tmp/amara-validation-2ab1bff8238a.BycBdY`, exit0. Its manifest records tracked-source hashes, dependency-lock hash, DEX hashes and ABIs; the exact candidate remains there.
- Installed on OPPO CPH1933 at `2026-12-10T21:59:11.646151+00:00`; installed version and complete APK hash match the tested artifact. The application UID was preserved.

| Check | Result |
| --- | --- |
| Flutter analysis and complete suite | Analysis clean;244 passed. |
| Android Debug |3,248 passed; zero failures, errors or skips. |
| Android Release |3,248 passed; zero failures, errors or skips; exact known-failing set empty in both variants. |
| Publication / learning / Promote backends |23 /5 /12 tests passed. |
| Native sanitizers |Five address/undefined-sanitizer regression groups passed. |
| Boundary and redaction checks |All required checks passed, including the negative fixture. |
| Installed artifact and controls |Exact APK hash verified; Owner Power and ad-publishing control files retain their pre-installation hashes. |

A bounded inspection hold allowed existing work to finish before the package update; the read-only queue check reported zero active claims and the existing owner interaction grace had elapsed. The temporary hold was released after the UI check. Owner Power remains On and ad publishing remains unpaused, matching the owner's prior settings. Only the OPPO was updated.

The first installation attempt stopped on a read-only ADB connection closure before any package installation. Its temporary hold was released. The retry reused the already reconstructed, hash-verified artifact and completed the in-place update. Both attempt logs are retained outside Git.

Physical acceptance confirmed the Settings footer shows build473, the installed Studio opens, and its Skoolies shop, channel picker, Sanaa collection filter, updated cards and product-preview action render on the phone. Opening the existing Terminal session and using Retry restored the fresh shop connection. Android's accessibility service was confirmed enabled and bound; no permission toggle was performed. No campaign activation, template-settings save, historical delivery replay or manual send was initiated by the installation. Normal autonomous work remains subject to the existing owner controls.

Device screenshots, minimal control snapshots and installation records remain outside Git at `/tmp/amara-studio-install-473/`. Phone verification does not establish a timed first-user three-second result, hardware video-encoding acceptance, or a new live group delivery.

## Product-photo visibility follow-up — source review

The owner reported that WhatsApp artwork was acceptable but the product photographs were too small. Four saved catalogue briefs were inspected read-only. Their original photographs are720×479/480 and match the content hashes embedded in their source filenames. Two saved JPEGs remained available for a direct before/after comparison. No source photograph, shop preference, destination, delivery receipt or publishing control was edited during this audit.

Classic square designs now give landscape and square photographs a broad stage, with a separate price row and the existing ordering panel. Portrait photographs above a1.2 height/width ratio use a tall stage beside the copy. Source proportions and corners remain visible. Exact flat pale margins can be trimmed conservatively; every differing product/print pixel remains included. Local amounts on tall cards have a separate line from their qualifier and unit, preserving the complete `/=` suffix. Square offer artwork shares the conservative margin rule. Reusable cache revision `square-photo-v2-hero` covers square classic/offer rendering, including promotions using a Sanaa template ID; existing publication bindings retain their original bytes. Portrait and ordinary Sanaa scenes retain their existing renderings.

The review exports44 real-product renders (four saved briefs plus four products × five designs × two themes) and20 synthetic long-header renders. At1080px output, the same coloured product features measure357→538px across in the pouch comparison and435→525px in the shoe comparison, approximately51% and21% wider. These are sample measurements using a fixed colour mask, not a universal improvement claim. The four product/design/theme boards and the direct saved comparisons were inspected at chat size.

The final targeted Debug run passed28 tests with zero failures, errors or skips: `WhatsAppProductVisibilityTest`, `CataloguePhotoBoundsTest`, `AmaraCreativeLibraryTest`, `AdStudioPreviewTest`, `AmaraSquareCollectionTest`, `AttentionSquareAdTest` and `AmaraSquareReviewTest`. Guards cover wide, square,4:5,3:4 and tall sources, complete corner retention, proportion, photo prominence, separate contact space, qualified-price line boundaries, hidden prices, pale/white products and faint print, fresh cache keys, unchanged portrait/Sanaa cache reuse and immutable prepared publication bytes.

Intermediate27-test runs passed, but manual review exposed a long local price breaking between `/` and `=` in a tall card. The final source adds a measured amount block and its native line-boundary regression. Evidence and reports remain outside Git at `/tmp/amara-photo-visibility-20261210/`; `native-accepted.log` and `source-review-manifest.json` describe the accepted source review. No customer assets or device snapshots were added to Git.

This is source acceptance only. No new distributable APK was produced and no installation or manual publication occurred. The connected OPPO was rechecked on473 /0.10.452. A future release requires a new version and the complete canonical release gate before approval and installation. This review does not establish WhatsApp recompression behaviour or timed first-user comprehension.

## Build474 / OPPO installation and Soko reference study

The owner explicitly requested installation on the connected OPPO and physical review on11 December2026. Build **474 /0.10.453** updates473 in place with larger classic square photographs, conservative pale-margin handling, intact local amounts on tall cards, and a full-width heading fallback for long offering names above portrait photos.

- Tested canonical source: `9a5293b85d70950ab327a47de5ab8dca5da4612c`; tree `0e9e79e695c045413f93b5c73572675bd4e1c373`.
- Full gate: `/tmp/amara-validation-9a5293b85d70.NNM0lN`, exit0.
- APK:185,013,021 bytes; SHA-256 `158579c908a0463d93137cad9e1ffd1fea7d81ede64deafcbf5d05738f295871`.
- Certificate SHA-256: `83a1760330649b8de634583dde0a3ec853751fcdddea41fbf2cf026315960729`, matching the installed473 artifact.
- Exact tested copy: `/mnt/data/Amara-474-9a5293b.apk`. No rebuild or resigning was used for transfer or installation. The bounded transfer reconstructed the exact APK, verified its complete hash on the phone, and verified the installed package hash again.
- Flutter:244 passed; Android Debug:3,256 passed; Android Release:3,256 passed. Both Android variants have zero failures, errors or skips and the exact known-failing sets remain empty. Publication, learning and Promote backend suites:23/5/12 passed. Five address/undefined-sanitizer native groups, boundary checks and redaction/negative fixtures passed. The manifest records tracked-source hashes, dependency-lock hash, DEX hashes and ABIs.

The first release process stopped before a complete Android result. A later full Debug run rejected sourcec83c687: `AmaraConversionSceneTest.producesReviewableSquareAndPortraitFixturesWithoutClippingLongCopy` exposed a narrow-title overflow, while `AmaraAdRendererTest.tallPhotoFitsSquareWithoutCroppingAndLongHeadlineFits` retained an obsolete photo-stage position assertion. The accepted source adds a measured full-width fallback and its portrait regression, and strengthens the tall-photo guard to at least700 visible rows while retaining aspect and header/contact containment checks. No failed test was disabled or waived. The corrected long-copy and tall-photo fixtures were inspected; logs from rejected/interrupted attempts remain outside Git.

ADB disconnected during validation and returned through a new connection. The reconnected phone's model, installed473 hash and app UID matched the preflight. One bounded transfer stopped on a copy-response error before any installation or maintenance pause; the retry reused only hash-matching chunks. Existing work was allowed to finish, active claims reached zero, and owner interaction grace elapsed before the update. The installed474 hash matches the tested artifact and the UID is preserved. Owner Power and ad-publishing control files retain their immediate pre-installation hashes.

Physical checks confirmed the Settings footer shows0.10.453 / Build474 and the updated Studio sample gallery renders on the OPPO. Opening the existing Terminal session and using Retry restored the Skoolies shop connection; the Studio showed the same four selected designs. The real catalogue loaded and the Preview tab presented a current product and the Calm design. The device link then dropped before Generate preview could be activated. No template-settings save or manual publication was initiated. A full live-product preview inspection and final settings snapshot require the connection to return. The inspection pause is bounded; its last recorded deadline is `2026-12-11T00:47:58.078Z`, rather than a persistent owner or publishing pause. That deadline elapsed while ADB remained unavailable. The implementation expires the hold automatically at its deadline; an explicit device-side clear and final settings snapshot could not be verified after the disconnection.

The owner also requested inspection of the public Soko24 homepage hero. The local reference is `/var/www/soko/apps/backend-laravel/resources/views/frontend/classic/shopper_home.blade.php`: line984 defines the translucent10% outer panel with8px backdrop blur; lines1480–1501 animate whole cards through small5–6-degree rotations, translation and scale. The discovery loop pauses on hover/focus/hidden pages and respects reduced motion. The Soko source was left unchanged.

A separate working study is at `/tmp/amara-soko-hero-review-20261211/amara-study.html`, using four verified original catalogue photographs, solid image/price surfaces and a650ms entrance that settles. Desktop and phone checks retain at least85% of card width for each photograph; reduced motion disables the animation. This is a standalone design comparison, not code included in474 and not a deployed website. It does not establish OPPO glass-rendering performance or timed first-user comprehension.

Device snapshots, minimal controls, install/transfer records and state are outside Git at `/tmp/amara-studio-install-474/`; private screenshots are in its mode700 `private` directory. They include an incidental notification during catalogue loading and are not public review assets. The test/artefact evidence does not establish a new live WhatsApp publication.


## Build475 candidate: full Studio UI and portrait photo review

The owner requested completion of every ad design review on the cable-connected OPPO and the entire Ad Studio360 UI. The UI now uses a compact business/channel header, readable four-tab navigation, larger square gallery samples, searchable product/design/promotion choices, a full-width generated canvas, explicit video frame selection and enlargement, collapsed captions and a single unsaved/save footer. Ad details scroll as one stable panel. Publishing and save controls adapt to large text. Prepared artwork retains its distinct delivery status in Saved ads.

A native matrix exercises all40 registered channel/design combinations through the production channel policy, with10 additional Status still variants. The initial real-photo matrix exposed oversized empty areas in Sanaa portrait videos, shrinking original portrait closes and product Typography without a photo. The revised Sanaa videos retain the larger still-artwork layout, complete-photo entrance and genuine alternate view, then hold the close for four seconds. Original portrait product designs retain a full photo stage through their close on Status, TikTok and YouTube. Product Typography retains photography while service Typography remains words-first. New reusable cache revisions preserve already-bound publication evidence.

Focused Studio widget checks, including explicit preview/no-save behavior, scoped saves, stale comparison rejection, search and320px/200%text handling, passed. A generated square canvas fits completely above its action at390×844. The expanded20-test Studio widget preflight now passes, including comparison-to-single-preview transition, complete portrait canvas fit and protection against losing unsaved choices on refresh. The40-case native matrix and Sanaa/policy/cache checks passed in the initial native preflight; one old portrait stage assertion sampled inside the newly enlarged product. Its replacement checks both stage edges and a stronger product span; the complete release gate must pass that check in both variants. Full release validation and the new installed-device review remain pending. Review inputs and outputs are external under `/tmp/amara-all-designs-oppo-20261211`; merchant photos and private device captures are excluded from Git. No manual publication, owner-control change or live campaign setting save is part of this review.


The OPPO reports720×1600 with display density360 and font scale1.0, giving a320px-wide Flutter layout. Its top system inset is64physical pixels and the navigation-bar inset is0. The gallery now uses compact two-column samples at that width, with shorter supporting copy and explicit sample labels. A regression checks both320×711 and390×844, including24px top/bottom safe padding, and requires the first design’s selection and Preview controls to be reachable on the first screen. The exact-size widget/native-image review passes. The source83 release run passed247 Flutter tests but was interrupted during Android testing to incorporate this device-specific layout fix; it is not an accepted release or an installation artifact. The final clean-source gate must be rerun for the committed compact layout.


## Build475 full gate and verified installation

Source `8461efa2f910954e3394d9c3bb82a02e9bda2135`, tree `972a25218b46b9308aadb2729c7eed9dac0e32ab`, version0.10.454 / code475. Clean-source validation `/tmp/amara-validation-8461efa2f910.a0EpEf` exited0. Flutter247, Debug3259 and Release3259 all passed with zero failures, errors or skips; exact known-baseline comparisons matched. Backend23/5/12 tests, offline learning checks, native5 regression groups under address/undefined sanitizers, side-effect boundaries and positive/negative redaction checks passed.

The40-design native matrix freshly generated by this gate is identical to the visually reviewed opening/product/closing frames. The10 Status stills and the five genuine-offer stress sets (doctor kit, goggles, logo service, gym bag and backpack) were also visually reviewed. This verifies the renderer and viewport regressions; it is not a timed novice-user study or completed physical-phone acceptance.

Exact APK SHA256: `f93b98cb423496d36f6101d255fc09cc3afd38b7f96d6f98279b57d844c04a4a`,185023693bytes, arm64-v8a/armeabi-v7a/x86_64. Signing certificate SHA256 remains `83a1760330649b8de634583dde0a3ec853751fcdddea41fbf2cf026315960729`. An exact hashed copy is `/mnt/data/Amara-475-8461efa.apk`.

The owner previously authorized installation and continued testing on the connected OPPO. USB installation used the exact gate artifact after two zero-active-claim observations and owner idle grace. Installed code475 and full APK hash were verified with UID10336 retained. Owner-power/creative-hold controls and the canonical saved Studio preferences matched immediately before and after the update. Installation evidence is outside Git under `/tmp/amara-studio-install-475`.

After verification, the device re-enumerated in charging-only boot mode, with no Android package/activity/settings services available. A normal boot was requested once; USB availability then dropped while booting. No actual475 Studio screenshots or hardware video cases have passed yet. The user has been asked to power on and unlock the phone, with the cable retained. The temporary inspection hold is bounded; its deadline and whether an explicit clear has been verified are recorded in `/tmp/amara-all-designs-oppo-20261211/installed.json`. Do not claim physical acceptance, or restore/clear independently changed owner controls, from the VPS results alone.

## Build476 offline template review

The owner reported that the OPPO is offline and requested further improvements. A new explicit portrait-art marker selects the revised renderer for new original/offer briefs. Previously bound briefs retain their historical renderer and immutable publication bytes. The cache revisions are `portrait-art-v3-distinct` and `sanaa-canvas-v7-clear-hierarchy`; the Sanaa portrait branch is pinned to its literal revision so a later revision bump cannot silently reinterpret it.

Editorial uses magazine type and a lightly tilted image, Showcase a translucent offer panel, Poster oversized condensed type and a graphic colour field, Gallery a dominant photograph with real additional views, and Typography condensed lettering with a photographic product stage. Ribbon and Spotlight retain distinct offer treatments without inventing a discount when terms are absent. Essential identity, amount and enquiry stay above the earlier measured expanded-caption boundary. Photos retain source proportions and corners. Only exact reviewed identities and original image hashes receive curated margin crops; the production downloader verifies those bytes. Other photos retain their complete content apart from the existing conservative blank-margin rule. Abstract services use type; custom physical goods keep photographic treatment.

Still preparation now supplies additional catalogue views to the current portrait renderer, consistently with Studio previews. Whole-image entrances settle; real alternate views crossfade and the primary returns for the close. The Sanaa annotation follows the photo's entrance transform. The local hardware-render probe initializes the bundled font independently of whether Studio has already been opened.

Native review inputs, outputs, videos and reports are outside Git at `/tmp/amara-portrait-improvements-20261211`. The first complete native pass at source `067e977` passed59 checks without failures/errors/skips, including200 channel/design/real-offer combinations,50 Status stills and four24fps scene videos. Its results are retained under `source-067e977-results`. The final sample/service refinement passed the focused checks described below. The full clean release gate remains pending and no476 APK has been produced. This is not an installation, a hardware-encoder pass or a timed three-second comprehension study. No live campaign preferences, owner controls, publications or client services are changed by the offline review.

The first wider matrix exposed a real pre-render rejection of the gym bag and backpack: native artwork inherited the automatic planner's two/three-word headline rule. Explicit registered native artwork now keeps the complete catalogue identity for measurement; ordinary planning and unknown template IDs retain the strict headline guard. The regression still checks those guards and now checks full names across all registered native designs. Current feed layouts also reserve the previously measured action rail, including whole-photo rotation/frame allowance; Status uses the additional available width. These are geometry checks, not new phone measurements.

Gallery samples now carry their actual channel and Sanaa revision, and Shorts samples pass the link-free artwork policy. The samples show production opening frames. The service refinement replaces large empty panels with a readable enquiry and restrained entrance, keeping critical buying copy still from frame zero. No provider cover is presented as portfolio evidence.

Final reviewed source is `980f28004257e64b4917672f50f64b52496f9161`, tree `bbf9ac9601da10a9e1ce443f2fd74404ca9818b8`. All60 focused Debug/native tests and20 Studio widget tests passed without failures/errors/skips. The native run covers all200 channel/design/offer combinations,50 additional Status stills and40 actual gallery samples. Every one of the500 matrix-frame hashes matched its exported JPEG. Pixel regressions cover readable first-frame identity/amount/contact, complete wide/tall source corners, actual additional views, service-cover isolation, primary-photo return, stable closes, feed action-rail clearance and the wider Status stage. The existing strict automatic headline planner, cache/binding isolation and historical Sanaa layouts remain covered.

Four production-scene videos were inspected at opening, entrance, both photo transitions, product view, close and signature. Each VPS export is720×1280 H.264,24fps,360frames/15seconds, with no audio. This verifies native scene layout and the review encoder, not Android MediaCodec or phone playback. The five real-offer opening boards, tall gallery, service enquiry, all40 sample-gallery images and compact320px Studio capture were visually inspected. In the first complete Doctor's Kit comparison, a fixed blue-pixel mask measured the visible product at348–349px before and514–528px after, about48–51% wider across the five original portrait designs; this is a sample measurement, not a universal product claim.

The external interactive review includes all four channels, five offers, ten designs per channel and all550 frame/still outputs, plus the four videos and sample-gallery boards. Browser checks opened all550 image choices at both390×844 and1440×1050, with correct dimensions, no script errors and no horizontal overflow. Studio UI captures use production widgets with a mocked bridge and native images; they are not phone screenshots. The review bundle is generated under `/mnt/data/Amara-template-review-476`. Source, rendering and widget evidence do not replace the required full clean release gate or physical OPPO acceptance.
