# Promote with your own creative

## Outcome

A seller opens Promote, chooses a poster, product photo or video ad, confirms the offer details, reviews Amara’s proposed ads, and schedules distribution across approved channels for a chosen duration. The same flow continues to support catalogue products and services.

This mission extends the existing Promote feature. Its implementation and device acceptance are pending. It was designed against source commit b60544b on December 7, 2026.

## Existing foundation

| Existing component | Reuse and extension |
| --- | --- |
| Promote screen | Add an upload source beside the catalogue picker and preserve the existing campaign cards |
| PromoteCampaign and PromoteCampaignStore | Extend the durable campaign source and retain campaign and slot identity, history, receipts and lifecycle observations |
| PromoteSchedule, PromoteAdmission and PromoteFocusPolicy | Reuse timed slots, cadence, caps, quiet hours, preparation capacity and coordination with ordinary work |
| PromoteCreativeBuilder | Add an uploaded-offer input and channel-specific output backed by an approved creative revision |
| AdStudioSettings, AdStudioPolicy and AmaraCreativeDirector | Reuse enabled templates, themes, optional fields, portrait/square compositions and deterministic variation |
| AmaraAdRenderer and AmaraVideoEncoder | Render images and supported motion ads from an approved brief |
| BoundTikTokMedia and channel publishers | Freeze exact output bytes before dispatch and preserve original transaction verification |
| Existing attachment picker | Reuse Android’s document selection pattern with media-specific import validation and durable private copies |
| Cards campaign observations | Extend the existing progress view with source, creative revision, destination and preparation blockers |

Current Promote target selection, activation and queue sources connect TikTok feed and WhatsApp groups. The destination enum also names Status, YouTube and Instagram. The application has publishers for these surfaces, but their Promote target selection and end-to-end adapters still need implementation and validation.

## Owner experience

### Start with an asset

The New boost sheet offers two actions, “Upload an asset” and “Choose from catalogue”. Uploading remains available when the catalogue cannot refresh.

The initial version accepts one main image or video, with optional supporting product images. Keep a preview of the selected file visible while details are entered. A standalone offer belongs to the current business workspace and can optionally link to a catalogue listing. It has its own durable offer ID. Catalogue IDs retain their existing meaning.

Required inputs are the asset, offer title and a response route. Prefill the response route from the business’s saved WhatsApp contact or product link and let the owner confirm it. A campaign name can be suggested from the title.

Optional details include description, price and currency, previous price, offer dates, service area, delivery terms, business name, logo, up to five features, preferred language and tone, and a call to action. Hide these behind “More details” until needed. Omitting a price produces creative without a price claim. A service can use an owner-supplied “from” price or quote request.

Use the paired business identity already required by Promote. Linking an uploaded offer to a catalogue product requires a matching workspace and owner confirmation of any conflicting facts.

### Choose creative treatment

| Choice | Behavior |
| --- | --- |
| Use my original | Preserve the supplied artwork or video, prepare a caption, and offer any required channel fit for review |
| Make variations | Build new layouts, captions, opening lines and supported motion treatments from confirmed details and source assets |
| Mix both | Include the original alongside approved variations and rotate the selected set across the schedule |

Default to preserving the original. Suggest a small initial set of three variations to keep preparation quick and review manageable. Additional versions can be requested explicitly. One uploaded poster can produce a framed square ad and a portrait motion ad using that poster. Product photo variants use the supplied product photos. The renderer must declare which inputs it needs before a template is offered.

For video, preserve its original audio by default. Offer reviewed fit, cover and caption changes first. Video trimming, embedded subtitles, extracted frames and video overlays need explicit processing support and previews before being exposed as available treatments. Image-template rendering and the current motion encoder alone do not establish arbitrary video editing support.

Give every preview its channel, media type and caption. Let the owner edit the brief, regenerate a version, choose templates, remove a version and select the final creative set. Editing a brief creates a new revision and invalidates affected approvals.

### Choose time and destinations

Offer 1, 3, 6, 12 and 24 hours, plus a custom duration within the existing 1-hour to 30-day range. Support “Start when ready” and a scheduled start, using an explicit business timezone.

List each actual destination separately, including the account or saved group. Show “Ready”, “Needs attention” or “Unavailable” with one actionable reason. Select ready destinations explicitly. A group with restricted posting access needs its permission resolved before selection.

Suggest a feasible number of posts from the chosen window, selected destinations, daily caps, preparation time, existing campaigns and available phone time. Let the owner adjust it within those constraints. Explain any capacity shortfall before activation. A six-hour window describes campaign duration. Post count has its own control and forecast.

The final review shows the approved creatives, destination allocation, first and last planned posting times, total posts and any limitations. “Start boost” activates that exact revision. For “Start when ready”, freeze the campaign clock when creative preparation and admission have completed. A scheduled start retains its chosen time and reports preparation delays. Pause and resume preserve the active campaign’s original window.

### Follow progress

Lead the campaign card with its thumbnail, title, time remaining, verified posts and next eligible post. Provide concise actions for pause, resume, stop and viewing results.

In results, show counts for creative versions and posting slots separately. A creative used in three destinations creates three delivery opportunities. Expose planned, preparing, verified, missed, held and uncertain slot states, plus the latest sync time. Queue completion must resolve through its original external receipt before it contributes a verified delivery.

Reach, enquiries, orders and sales appear only when corresponding evidence is available. Label missing measurements “Unavailable”. Any channel-specific reach data requires actual attribution to that campaign or post.

## Design the boost around the seller’s goal

After import, show the original immediately. Ask “What should customers do?” and offer goals the business can fulfill, such as “Message me”, “Visit my product page” or “Request a quote”. Use the goal to suggest a response route, caption and template. An owner with a finished poster can confirm the facts, keep the original and proceed directly to the plan. Show variation controls on demand. A saved offer can be boosted again after confirming its current price, dates, assets and destinations. Each run gets a new campaign identity.

For example, a salon uploads a braiding poster for UGX 45,000, selects “Message me” and chooses six hours. Show the extracted price next to the poster for confirmation. Offer a square WhatsApp group preview with “Message us to book” and, if the renderer and account are ready, a portrait TikTok preview that keeps the price visible. Show the actual group names, account, times and expected post count before launch. The seller can remove TikTok and immediately see the revised schedule. This example provides illustrative offer facts. The product must use the seller’s actual facts and live capacity.

When the requested plan cannot fit, show the specific constraint and recalculate feasible choices from admission. For example, if a saved group’s interval leaves one slot in six hours, show the one-post plan and the earliest longer window that admits the requested count, if one exists within the supported range. Display the business-local end time before the owner confirms a change. Recheck availability on activation. A changed destination, longer window or reduced commitment needs a revised review before first dispatch.

## Show what the boost achieved

Save the launch commitment, including its original slot count and approved destinations. The closing summary answers three questions in order. Where did the ad appear? What customer response could be measured? What is worth trying next? Link each verified post to destination, creative and timestamp using the existing receipt. Display a post link only when one is available. Preserve original planned totals for stopped and partially delivered campaigns.

For the first release, delivery can be proven even when customer response is unavailable. Later, an owner can opt into a campaign-specific response link or booking code where the channel supports it. Preview the exact link or code before approval. Count a click, an inbound enquiry and a confirmed booking separately and only when a corresponding event is attributable. Deduplicate repeated ingestion of the same event. Display the measurement period and distinguish an observed zero from unavailable tracking. Cross-channel comparisons require comparable measurement. Sparse evidence can support a suggestion for the next run, such as trying a different opening, without declaring a winning creative.

### Product acceptance walkthrough

- From a fresh poster and a saved business contact, complete an original-only draft without typing the same visible facts twice. Verify every extracted fact remains editable and that skipping variations avoids generation work.
- Change a six-hour plan from two destinations to one. Confirm the preview, scheduled slots and launch commitment all reflect that change. Simulate a capacity loss between review and activation and verify the owner sees the revised plan before dispatch.
- Finish a four-slot fixture with three verified deliveries and one uncertain outcome. Both phone and Cards must show 3/4 verified with the unresolved destination identifiable. Reconcile a late receipt and confirm the same campaign becomes 4/4 without another dispatch.
- In the later measurement stage, replay a response event and confirm it is counted once. Disconnect tracking and confirm the results show unavailable coverage for that period.
- Repeat an expired offer. Keep the saved artwork, flag the expired dates, require review and preserve the original campaign’s results.

## Amara’s creative brain

1. Inspect the selected media locally for type, dimensions, orientation, duration, audio presence and decode support. Extract candidate text from an image through available OCR. Extraction produces suggestions for the editable brief.
2. Ask the owner to resolve conflicting price, contact, offer-date or product facts before producing an approved revision. Retain the supplied facts and their source. Model suggestions may change presentation, hooks and phrasing. Claims about stock, performance, discounts and delivery require explicit supporting facts.
3. Produce a structured creative plan from the confirmed brief and actual template capabilities. A plan includes template, required inputs, format, caption, aspect ratio, source digest and revision.
4. Check channel fit and render previews. Keep price, contact details, dates, product identity and essential artwork legible. Preserve the full poster inside padding where cropping would remove information. Surface low resolution or unreadable text with an actionable choice.
5. Freeze each approved rendition’s digest, caption, workspace, creative revision and permitted destinations. A model outage leaves saved drafts and approved originals available. A failed generation shows retry and original-asset choices.
6. Use verified creative/delivery outcomes to improve later suggestions. Learning records can describe template and navigation outcomes. Sharing business media or private captions across workspaces requires the relevant existing data-sharing controls.

Suggested variations include a direct offer, a feature-led explanation and a customer-response prompt, each supported by the same confirmed offer facts. Language variations need owner review of prices, contacts and meaning. Automatic creative selection remains within the approved set.

## Durable source and media model

Add a versioned source discriminator for catalogue offers and uploaded offers. Existing campaign records decode as catalogue campaigns. Uploaded offers have a workspace-scoped ID, confirmed brief revision and immutable source asset reference. Primary source identity belongs in campaign, work and creative records so every channel can validate the same object.

Store an asset manifest containing a stable ID, MIME type determined from the file, content digest, byte size, dimensions, duration where applicable, workspace, import time and preparation state. Copy selected content into private storage with a bounded streamed import, cancellation cleanup and atomic finalization. A temporary picker URI must not be the only source for future slots.

Set the initial video import ceiling at the existing 40 MiB bound-media limit. Validate actual format and supported codecs, decoded image dimensions, orientation and duration. Return the actual limit and incompatibility reason to the UI. Increasing limits requires corresponding storage, renderer and channel verification.

Keep originals separate from renditions and transient work. Estimate original, preview and output storage before import and preparation, respecting the existing reserve. Prepare a bounded number of renditions at once. Reference-count against campaign revisions and active jobs. Retention may reclaim superseded previews and safe closed-work renditions. Original assets referenced by active campaigns and evidence needed for unresolved delivery retain their protection. Offer an owner-reviewed archive action when eligible files cannot satisfy the storage requirement.

Import completion, cancellation, app restart, duplicate file selection and concurrent preparation must leave a consistent manifest. Two businesses importing identical bytes retain independent access and ownership. Campaign edits never change already-dispatched media or receipts.

## Channel integration

| Surface | Required Promote work |
| --- | --- |
| TikTok feed | Accept approved uploaded images/videos through the existing guarded publisher, verify the configured account and preserve media/caption identity |
| WhatsApp groups | Adapt captioned image/video delivery to each exact authorized group and its saved interval |
| WhatsApp Status | Add target discovery, readiness, scheduling and status-specific verification to Promote |
| YouTube Shorts | Add channel-bound Promote scheduling, supported video preparation, audience selection and publication receipts |
| Instagram feed/Reels | Add account-bound targets and format-specific adapters using the installed publisher’s supported surfaces |

Each surface becomes selectable after its full path is implemented and its readiness is established. Source validation happens at creation and again before dispatch. Public social comments, direct customer chats and unapproved groups retain their existing authorization paths.

Renditions can differ by channel, including square group artwork and portrait social video. Use the existing channel rules for contact information, links, audio, audience settings and supported length. Identify a platform mismatch during preview so the owner can select a compatible version.

Imported media enters the ordinary claim, prepare, dispatch, verify and finalize flow. Work keys retain campaign, slot and exact destination identity. Concurrent campaigns participate in the same cadence and daily capacity calculation. On reconnection, expired slots receive a recorded outcome and future slots retain their scheduled spacing. Uncertain actions reconcile against the original effect.

## Implementation sequence

1. **Source contract and import.** Add backward-compatible campaign serialization, workspace-scoped uploaded offers, bounded local media import and the source chooser. Complete cancellation, integrity, storage and restart handling. Deliverable is a saved uploaded-offer draft with a durable preview.
2. **Creative review.** Add offer details, source extraction suggestions, original/variations/mixed treatment, an Ad Studio input adapter, renderer capability checks and approved immutable revisions. Deliverable is a reviewed set of channel-compatible creative assets.
3. **First complete campaign.** Connect approved uploaded sources to TikTok and WhatsApp groups, extending existing activation, admission and receipt logic. Deliverable is a timed campaign that finishes with reconciled phone and Cards slot totals.
4. **Additional channel adapters.** Connect WhatsApp Status, YouTube Shorts and Instagram individually, exposing each after format and account verification are complete. Deliverable is independently verified scheduling and delivery on every selected surface.
5. **Results and release.** Extend Cards, add lifecycle and preparation diagnostics, finish accessibility/error states, and run a complete uploaded-asset acceptance campaign on both supported phones. Validate and install through the existing release process when authorized.

## Acceptance evidence

| Scenario | Required result |
| --- | --- |
| Catalogue regression | Existing campaigns decode and their original content, schedule and receipt identities still resolve |
| Standalone upload | Save an image or video offer without creating a catalogue listing and without requiring a catalogue refresh |
| Picker and storage | Cancel, oversized file, unsupported codec, truncated copy, changed URI access and low storage produce clear recovery choices and consistent files |
| Confirmed facts | Conflicting extracted price needs resolution; omitted price stays omitted; regenerated copy preserves confirmed contact, currency, dates and terms |
| Template compatibility | One-photo, multi-photo, poster and video briefs offer only supported treatments; final rendering validates actual usable inputs |
| Revision stability | Changing a brief invalidates affected previews; scheduled work uses its approved revision; retries retain exact media and caption |
| Original treatment | Approved original file identity and audio are retained through any declared channel normalization, with a reviewed normalized rendition where required |
| Timed plan | One-, six- and twelve-hour forecasts respect actual destination intervals, preparation time, quiet hours and overlapping boosts |
| Durable scheduling | Restart, reconnect, double activation and repeated queue proposals retain one original slot identity and prevent duplicate dispatch |
| Owner controls | Pause/stop takes effect before new dispatch; an unresolved receipt retains its original reconciliation path |
| Channel delivery | Verify the exact account/group, output and receipt independently for each surface, including account switches and posting restrictions |
| Results | Phone and Cards agree on terminal slot totals and sync freshness; generation counts and delivery counts remain distinct |
| Device trial | Complete fresh campaigns on TPS and OPPO with approved uploaded inputs, recorded free storage and per-channel receipts |

A successful initial pilot needs every planned slot accounted for, exact-target evidence for each claimed delivery and zero duplicate dispatches. Report the verified/planned ratio with holds, misses and uncertainty visible. Broader reliability claims need repeated campaigns across supported media types and channels.

## Uploaded offer implementation, December 7

The default path accepts one asset and the seller’s offer details. “Start boost” prepares and schedules eligible destinations from the shop’s existing settings. Each admitted destination gets one slot within the chosen window. The seller can inspect the resulting schedule and use the existing pause and stop controls. This supersedes mandatory per-creative and per-destination review in the initial mission. The first implementation preserves the original for WhatsApp, fits it in a portrait video for TikTok and Instagram Reels, and generates a separate text-based offer card for YouTube Shorts. Existing channel restrictions, signed shop checks and receipt requirements apply.

The VPS is the library of record. The default allowance is 2,000,000,000 media bytes per signed seller across shops and devices. A transaction admits the original and its renditions together. Identical renditions within the same shop count once. File access is scoped to the paired device’s current signed shop. Device copies use the existing local storage reserve. Cards can override an individual seller’s allowance. Automatic billing-plan synchronization, a visual template picker and per-creative conversion attribution remain later work.

Acceptance requires separate results for media preparation, scheduling and verified publication. An HTTP retrieval or a successfully rendered Short is preparation evidence. A public delivery needs its own device receipt for the scheduled account or group.
