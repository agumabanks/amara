# Ad Studio 360: retain originals, add Sanaa

This continues the Doctor’s Kit review in the canonical repository. The owner changed the direction gate: keep every existing template, add all three Sanaa directions, let each business choose which designs are used, and make Studio easier to use and extend. The optional custom-template-builder question was not required for this work; this change provides an extensible developer catalogue and owner selection, rather than an arbitrary canvas/code editor.

## Resulting behaviour

- All seven existing Studio IDs per placement remain available: the five original square designs and two offer treatments; the five portrait/motion selections and two offer treatments.
- Sanaa Discovery, Sanaa Annotation and Sanaa Editorial are added to each supported channel. There are ten choices per channel. Existing defaults and saved selections do not enable new designs automatically.
- Selection is saved atomically per business and channel. Existing rotation and stable creative bindings remain in place. Disabling a template affects future preparation under the existing revision rules; it does not rewrite publication media, receipts or uncertain prior effects.
- Studio has collections, search, sample labels, natural-height template cards, explicit “Use for new ads” checkboxes, selected counts, and persistent Save/Compare actions. Small screens and larger text use a single column when needed.
- Owners can compare up to three designs with the same offering and current options. Previewing a disabled design or unsaved options does not save choices, enable it, enqueue work or publish. Comparison stops if offering fingerprints change between responses.
- New motion previews include a separately composed portrait artwork view, timestamped frames and an explicit Play action. Play renders a local MP4, opens an existing viewer through a read-only FileProvider grant, and uses a separate bounded preview cache. It never writes publication bindings or changes publishing pause/owner power. Local encoding does not report queue activity.
- Owner edits remain staged until Save. An enabled channel needs at least one selected template; turning the channel off permits no selection. Resume publishing retains its existing confirmation and separate setting.

## Native art direction

All three new IDs enter `SanaaScene`; original IDs continue through the existing scenes. Confirmed promotions retain the existing promotion composer and its verified terms.

| Family | Still | Motion |
| --- | --- | --- |
| Discovery | Oversized condensed lettering and a dominant, complete product. | The inspected Doctor’s Kit source begins at the toy stethoscope, then reveals the already-open case; a genuine second angle follows when available. |
| Annotation | Heavy Barlow lettering, warm paper and a purposeful mark. | The inspected tool loop draws and settles. Unrecognised items get a restrained line identifying their catalogue name, without an invented detail callout. |
| Editorial | Asymmetric portrait, deliberate negative space and a navy field in Automatic theme. | A restrained photographic reveal, a clean cut to another actual view and a product-led close. Abstract services use type and a relevant enquiry prompt. |

Square and portrait stills are composed independently. New videos are eight seconds at the existing native 720 × 1280 / 24 fps contract, with a four-second steady close. Full-resolution static exports remain 1080 square or 1080 × 1920 portrait. Product identity, full local amount, qualifier/unit and full ordering route fit above the measured OPPO expanded-caption boundary. Long video names receive a measured multi-line area; the photo stage reserves that space instead of truncating the name.

Barlow and Barlow Condensed are bundled offline with SIL OFL licences. The Sanaa signature combines related lettering, a full UGX amount, a clear WhatsApp row, a lime corner and a six-pixel-at-1080 annotation stroke. Editorial work can stay quiet. No audio or fabricated product photography is introduced. Outfit is an existing UI family; its licensed test fixture makes widget review captures readable offline.

The Doctor’s Kit contour and stethoscope mark are tied to two inspected photo hashes. A third inspected hash supplies a crop around the complete Black Green Swimming Goggles; its full photograph returns during the context beat. This removes empty surface from the hero without inventing an angle or clipping the goggles. Original download bytes are checked before JPEG normalisation. A changed image, changed primary image, wrong offering identity or known conflicting catalogue photo must not receive the old crop or mark. Unrecognised physical photos retain their complete content. Abstract services do not use their cover image as evidence of client work; explicit custom physical goods such as branded pens remain photographic. Existing admission rules for catalogue eligibility are preserved.

New copy keeps full catalogue identity rather than the old short-headline limit. Swimming is restored only when the listing description supports it; Pugs + Hugs is used only when present in that listing. New Sanaa captions drop unrelated generic hooks. Original template copy is retained for comparison.

## Verification and release status

Build number reserved: **470 / 0.10.449**. This document does not authorise installation or publication. Installed build 467 is unchanged until the owner approves an exact validated artifact.

Validation outputs live outside Git at `/tmp/sanaa-studio-20261210/`. The first native check passed 21 tests. The larger native review ran 42 tests with one failure: a long video name exceeded its readable box. The fix measures the full name and reserves space for it. Earlier incomplete/failed attempts are retained and are not release acceptance.

The Studio UI suite passed 13 tests before the final artwork-inspection additions, and the readable-font widget review passed. The 468 gate passed all 241 Flutter and 3,231 Android tests per variant, but the subsequent real goggles export exposed a preparation failure: its four-word catalogue name was rejected before the new scene. Candidate 468 is superseded and must not be installed. New Sanaa preparation now explicitly carries the complete catalogue identity; legacy fallback also preserves the verified noun “Swimming Goggles.” The new regression exercises full identity before scene selection. Build 469 requires fresh complete validation. Final source validation and the release gate must be recorded in `ACCEPTANCE.md` before calling this a validated candidate.

Review outputs are native Android Canvas/Skia renders. VPS review MP4s encode those exact frames using FFmpeg; they are not claims of hardware MediaCodec acceptance on the OPPO. Widget captures run production Flutter widgets with a mocked read-only bridge and native raster inputs. They are labelled widget previews, not screenshots of an installed new build. Physical acceptance of candidate Studio controls, viewer intents and hardware encoding follows installation approval.

The prior OPPO profile/search/action-rail/expanded-caption measurements are documented in the Doctor’s Kit review. New artwork must be checked against those measurements and the actual installed TikTok surface after installation. No claim is made that an independent cover uploader has been added; portrait artwork is an inspectable render, and existing posting/cover-selection behaviour remains in place.

No device controls, shop contacts, campaigns, publication requests, receipts or client services were changed during this source work. No APK was installed and no live publication was attempted. Later read-only diagnostics on both phones recorded their current On/unpaused state and existing group-posting blockers; see `GROUP-POSTING-STATUS.md`. Diagnostic logging and read-only directory queries did not alter posting authority. The older `Sanaa-Agent` checkout and its unrelated local work were preserved; all application changes are in the canonical repository.

See [TEMPLATE_GUIDE.md](TEMPLATE_GUIDE.md) for extending the catalogue and [ACCEPTANCE.md](ACCEPTANCE.md) for final evidence.

The complete 469 gate passed (241 Flutter, 3,233 Android each variant), and all nine MP4 review clips played muted at normal speed. Visual inspection rejected an internal word break in Editorial “Swimming.” Candidate 469 is superseded and must not be installed. Candidate 470 adds whole-word fitting, a larger separate composition for portrait product sources, and a hash-verified front view for the Grey M&Y gym bag so its close keeps the stronger view. These changes need actual-art preflight and a fresh complete release gate.
