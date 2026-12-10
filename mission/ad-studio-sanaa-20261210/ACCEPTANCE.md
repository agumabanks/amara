# Ad Studio 360 / release and device acceptance

Current status: build473 passed full release validation and is installed on the OPPO CPH1933. The connected shop and updated Studio gallery were inspected on the phone. The candidate470 record below is historical; the build473 installation record follows it. See `GROUP-POSTING-STATUS.md` for the separate group-delivery investigation.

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
