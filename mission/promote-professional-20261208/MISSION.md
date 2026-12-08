# Professional Promote creative refinement

Continue the canonical Promote mission from build 450. The client should supply media, choose an intentional composition, adjust framing and short copy, review the actual video and authorize a boost. The quality reference is the existing daily Amara ad system and the simple visual editing described by InShot; do not copy their branding or claim feature parity.

## Build 451 scope

- Five original composition families with four colour treatments each. Portrait 9:16, feed 4:5, square 1:1 and landscape 16:9 have independent geometry, rather than stretched portraits. Export sizes are 1080x1920, 1080x1350, 1080x1080 and 1440x810.
- Strong headline, complete price pill, optional logo/brand and concise CTA. Left/centre/right alignment applies to every copy element. Only a uniform outer logo canvas is trimmed, without changing its source. Long headlines/details can ellipsize on artwork; the full supplied copy remains in the caption. Prices fail with shortening guidance rather than silently dropping pricing terms.
- Portrait text and logo boxes stay within x=48..672, y=180..832 on the logical 720x1280 canvas. Photography may extend behind social UI; margins are conservative guidance, not a guarantee for every platform caption or device overlay. Keep important product detail visible and inspect the channel preview.
- Compact thumbnail scene strip with drag ordering, accessible earlier/later buttons, edit and removal. Local fit/fill, zoom, focal position and 90-degree rotation preserve source files. Video trim preserves synchronized original audio. Minimum retained clip is half a second; complete output remains at most 60 seconds.
- Modern one-photo designs use the same video-review requirement as multi-scene designs. Cross dissolves retain the sum of selected scene durations. Framing/pacing/copy/canvas changes invalidate both approvals.
- Nonportrait designs require separate primary and portrait video approvals. The backend retains their exact bytes: groups use the primary export; Status, Reels and TikTok use the approved portrait. Legacy offers retain existing hashes and channel bindings. Shorts keeps its separate title/price card and the UI explains that difference.
- An explicit Open Terminal action helps renew an expired signed shop session. It does not change accounts or bypass shop validation.

## Acceptance and evidence

Before release: the native/server layout contract must agree for all 20 aspect/family pairs; all 80 actual native design/ratio outputs must decode at their specified dimensions and remain distinct within each ratio. Review contact sheets rendered from real supplied shoe media outside Git, including logo legibility and title/price/CTA placement. Synthetic decoded backend tests cover all four canvases, trim, rotation, matte, duration and audio; HTTP tests cover exact channel bytes and legacy behaviour. Widget tests exercise 320px editing, both required approvals, declined portrait review, edit invalidation and payload persistence.

Full release validation must run from committed clean canonical source and retain original failures/attempts. Install only that exact candidate on both phones, then verify installed SHA-256 and versionCode. Physical acceptance must exercise scene editing and video approval without submitting a synthetic boost. Record which cases were actually exercised rather than assigning a subjective professional-quality score.

## Background removal

Owner supplied https://ai.farzone.co/bg/v1/ with multipart remove, base64 remove, models and health endpoints. This VPS has no /opt/bg-remover/README.md. The public models endpoint currently requires an API key. Server docs/authentication configuration remain unconfirmed; a pending owner clarification asks for their location rather than a pasted secret. Do not embed a service key in Android or guess the provider contract. Optional background removal should keep the original, preview transparency over the chosen matte and support restoration; it is not implemented or accepted in this increment.

## Remaining mission

Durable unfinished drafts, free overlay positioning/timing, music/voiceover/captions, undo/redo history, independent timed client usability and end-to-end verified distribution remain separate acceptance work. Do not describe this editor as an InShot replacement. Existing publication claims, same-content suppression, uncertainty, owner controls, account/shop isolation and Shorts safeguards remain authoritative.

Historical delivery evidence remains 2/12 verified on the sampled OPPO campaigns and 0/3 on the completed TPS campaign. A measured battery hold is a confirmed blocker; it does not explain every historic miss. Do not replay old or ambiguous slots or infer reach/conversion from these counts.


## Build 451 release and measured acceptance

Build source: `d1e46886b5335e980188c34535e1354374084797`. APK SHA-256: `e8692f3dda8f04af770d6b881837e2307d7896d2eb62724940cd53c0876f0746`. The exact validated candidate is installed on OPPO CPH1933 and TPS450M; versionCode 451 and installed hashes were verified on both. The temporary installer URL was removed. Documentation recorded after the build does not change its source identity.

Official `scripts/release/validate.sh` completed from clean committed source on its first full attempt. Both Android variants passed 3,161/3,161 tests, with no failures, errors or skips and exact known-failure-set comparison. Flutter passed 210 tests; the focused Promote widget suite passed 19. Promote backend passed 9 tests / 130 assertions. Required boundary, evidence-redaction, native and certificate checks passed; the native sanitizer run reports five regression groups and zero failures. No test threshold, failure baseline or test source was changed to obtain a passing rerun. Validation, dependency locks, source/DEX hashes, ABI and certificate evidence are private at `/tmp/amara-validation-d1e46886b533.CYCNpP`.

All 80 native design/aspect renders decoded at their prescribed export sizes, with 20 distinct outputs within each aspect. Contact sheets and a six-second H.264 1080x1920 sample are actual native/backend output, using supplied shoe media with explicitly illustrative copy and pricing. They are review examples, not approved client offers or an advertising-effectiveness measurement. Files: `/mnt/data/Amara-professional-template-preview.jpg` and `/mnt/data/Amara-template-motion-preview.mp4`.

The four PHP service/controller files were deployed after the backend tests passed and were verified byte-for-byte against the tested source. `PromoteFrame` autoload was verified. Backups and deployment hashes are private under `/tmp/promote-professional`. No service restart or historical rendition migration was performed.

### Physical editor and export checks

OPPO passed selection of exactly `01-test.jpg` and `02-test.jpg`, fit/fill selection, 90-degree rotation, applying edits, accessible reordering, square-canvas selection, design generation, native playback, Keep editing, primary approval, declined portrait approval and final portrait approval. Start boost remained gated until both formats were approved. The editor was then closed without submitting a boost. Captured square and portrait outputs both measure exactly **5.000 seconds**, respectively 1080x1080 and 1080x1920, with audio streams. Decoded square frames confirm the green second fixture first and the rotated/cropped purple first fixture second. Evidence: `oppo-smoke.log`, `oppo-exports.json`, `oppo451-square.mp4`, `oppo451-portrait.mp4` under `/tmp/promote-professional`.

TPS passed the exact `05-clip.mp4` path using keyboard focus/activation in Android DocumentsUI, fill, 90-degree rotation, applying edits, square composition, native playback, Keep editing and both required approval/decline states. Captured square and portrait exports both measure **7.208333 seconds**, respectively 1080x1080 and 1080x1920, with audio streams. The test boost was not submitted. Evidence: `tps-smoke4.log`, `tps-exports.json` and the two `tps451-*.mp4` files in the same private directory. Clip trimming and seeking were exercised in widget and decoded backend tests; this physical run did not change trim endpoints.

The three earlier TPS attempts did not complete selection through coordinate input. The device changed between portrait and landscape, while the original harness cached natural portrait dimensions; a separate captured app return occurred during the interrupted attempts. No new Amara crash appeared in the captured crash buffer. Before the passing run, diagnostics confirmed inspectionHeld=true and work-loop state WAITING. The passing keyboard path establishes clip editing/rendering evidence, not reliable touchscreen picker selection. Keep the failed logs and this remaining touch-selection gap visible; do not describe the whole module or paying-client readiness as accepted.

Final cleanup verified OPPO's original 15-second screen timeout, TPS's original 10-minute timeout, TPS auto-rotation=1/user rotation=0, both inspection holds released (`until=0`) and both overlays running. All three OPPO campaign payload/state rows and the one TPS campaign row remained byte-for-byte unchanged from the baseline snapshots. Slot outcomes remain OPPO 2 VERIFIED, 1 HELD, 6 MISSED, 3 CLAIMED; TPS 3 MISSED. There was no new test campaign or publication replay. These observations do not improve the historical delivery rate or establish reach/conversion.

### Honest remaining gaps

Background removal is not integrated: this VPS lacks the supplied `/opt/bg-remover/README.md`, and the public models endpoint requires an API key. The pending clarification requests the docs host and server-side key location/name, never a pasted secret. Authentication header and multipart field conventions must be checked against those docs before implementation. Existing transparent PNG imports retain alpha in local thumbnails.

Touchscreen picker consistency on TPS, durable unfinished drafts, free overlay positioning/timing, music/voiceover/captions and independent timed client usability remain unaccepted. Hardware logo/detail variations, deliberate network/render failure recovery, full library/copy/quota/lifecycle flows and a fresh authorized real delivery/receipt trial remain open. No new live-delivery claim is supported by this increment. Preserve the existing Shorts treatment and publication/account safeguards.
