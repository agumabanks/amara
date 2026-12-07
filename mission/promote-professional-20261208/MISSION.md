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
