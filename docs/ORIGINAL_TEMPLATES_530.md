# Original product templates — internal candidate 530

Build 530 (`0.10.509`) adds Pure Space, Signature Halo and Diagonal Deal to the existing eighteen templates in every channel. The native registry supplies the Flutter picker; the new collection is **Original studio**. Existing IDs, default selections, rendering revisions and posting safeguards remain unchanged. The new family has artwork identity `original-studio-v1`.

## Compositions and media

- **Pure Space:** warm white, left-aligned Black headline, off-centre hero, restrained green accent and a ground shadow for verified cutouts.
- **Signature Halo:** deep plum, centred Black headline, layered rose/coral/gold arcs behind the hero, warm gold ordering action.
- **Diagonal Deal:** mustard diagonal retail stage, restrained red edge and action, upright headline and horizontal catalogue price. The template name never becomes a discount claim.

One listing and one ordering action appear in each composition. No QR, extra offer badge, invented saving or urgency. Active promotions continue through the existing listing/date/current-price validation. Expired or absent promotions use the regular catalogue price. The artwork displays the bound current price without inventing a comparison price.

Previews, 1080-square and 1080×1920 still exports, and portrait video share `OriginalProductScene`. Native source transparency and reviewed silhouettes are preserved; ordinary opaque seller photographs remain intact inside a frame. Uncertain cutouts are not fabricated. Headings use the existing measured `CommercialTitle` fitter, real 900 weight, at most two lines, and retain full catalogue titles in data. Impossible unbroken identifiers fail rather than clip or silently corrupt a model name.

The 30-second film introduces the hero, visits genuine supplied catalogue views/detail crops from 4.8 to 22.5 seconds, returns to the complete primary image, reveals price at 23.4 seconds and the single CTA at 25.3 seconds. All closing pixels hold from 26 seconds. Zoom is capped by source resolution. Each new design has its own sound pitch; the previous eight soundtrack pitches are unchanged. Picker thumbnails show the complete closing composition.

## Regression coverage

`OriginalProductSceneTest` covers six public synthetic listings with varied aspect ratios, transparency and texture; all four channels; explicit line breaks and long titles; impossible unbroken identifiers; distinct compositions; genuine detail movement; identical closing frames; real 900 type; production still/preview exports; registry preservation; active/expired promotion price behavior; and 30-second soundtracks. An optional `ORIGINAL_REVIEW_OUT` exports images; `ORIGINAL_FILMS=1` also exports local review films through the existing native review helper. These are review films, not Android MediaCodec acceptance evidence.

`ProductCampaignTest` continues to run its original eight v7/15-second cases. Those loops are explicitly scoped to the historical family because these three templates have never had a 15-second revision. No old case or assertion was removed. The current 30-second Studio and registry matrix tests include the new entries. Flutter coverage checks discovery and saving all three choices while preserving existing selections.

## Release status and handoff

This is source for a candidate, not an approved distributable. Build/test work stays on the VPS; the Mac handles verified phone installations. No device access, publication, deployment or service restart is part of this change.

The managed session blocks local sockets required by Gradle, and Flutter tooling attempts a blocked package-cache fetch. LeakSanitizer cannot complete under the session's process tracing. The required clean-checkout `scripts/release/validate.sh` gate must pass before any APK is distributed; supplemental direct Kotlin/JUnit checks against existing compiled dependencies cannot replace it.

After the full gate succeeds, preserve its uniquely named output directory and use `scripts/release/artifact_manifest.py` to record the exact artifact, source commit/tree and hashes, dependency lock, DEX hashes, ABI and certificate. Keep all existing 529 artifacts. Do not silently rebuild or sign a replacement for installation. Phone-specific MediaCodec, retained-settings and installed-hash checks remain with the Mac operator.

The commit itself is also blocked in this managed session: this checkout is a Git worktree whose index is at `/var/www/cards.sanaa.ug/amara-canonical/.git/worktrees/amara-headlines-529/index.lock`, outside the writable roots. `git add` returned `Read-only file system`. `scripts/release/validate.sh` was invoked and correctly refused the uncommitted source. No distributable APK was produced and no 529 APK was overwritten.

## Changed paths

- `app/build.gradle` — increasing internal version.
- `app/src/main/kotlin/co/sanaa/agent/actions/OriginalProductScene.kt` — the three native compositions.
- `app/src/main/kotlin/co/sanaa/agent/actions/AmaraConversionScene.kt` — exclusive dispatch into the new renderer.
- `app/src/main/kotlin/co/sanaa/agent/actions/AdStudioPreview.kt` — completed picker samples and transparent synthetic sample imagery for the new designs only.
- `app/src/main/kotlin/co/sanaa/agent/actions/ProductSound.kt` — three soundtrack pitches without indexing past the previous eight.
- `app/src/main/kotlin/co/sanaa/agent/actions/ProductAdScene.kt` and `ProductStage.kt` — exhaustive family handling; historical rendering remains unchanged.
- `app/src/main/kotlin/co/sanaa/agent/modules/ProductAdTemplate.kt` and `AdTemplateRegistry.kt` — IDs, labels, descriptions, collection, artwork revision and 30-second classification.
- `app/src/main/kotlin/co/sanaa/agent/modules/AdStudioPolicy.kt` — retain verified listing/gallery identity for the new compositions when a configured promotion exists.
- `app/src/main/kotlin/co/sanaa/agent/modules/ProductDirection.kt` — neutral ranking for the new opt-in families.
- `app/src/test/kotlin/co/sanaa/agent/actions/OriginalProductSceneTest.kt` — new production graphics, policy and media regressions.
- `app/src/test/kotlin/co/sanaa/agent/actions/ProductCampaignTest.kt` — explicitly retain the original eight historical 15-second cases.
- `flutter_ui/test/ad_studio_templates_test.dart` — picker discovery and persistence.
- `docs/ORIGINAL_TEMPLATES_530.md` — this handoff.
