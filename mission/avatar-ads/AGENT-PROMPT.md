# EXECUTE: Amara Avatar Video Ads — replacement mission

## Authority and outcome

The owner has canceled the Live Commerce approach and requested a setup-gated, enable/disable **Avatar Ads** module inside the existing Amara posting workflow. This prompt supersedes all Live/virtual-camera/system-image/overlay/screen-share mission instructions. Read `mission/avatar-ads/IMPLEMENTATION-REVIEW.md`, then inspect current source and applicable AGENTS.md. Preserve concurrent work; do not assume an earlier report represents the latest checkout.

Deliver finished ordinary MP4 advertisements containing the seller's recorded face/presenter alongside the existing product creative. Amara posts the file through its existing Accessibility automation. No TikTok/YouTube API, root, system app conversion, virtual camera/microphone, MediaProjection, overlay window, long-running LIVE state machine, live comment reader, live schedules or replay publishing.

Do the coding and private validation, not another planning-only response. Complete every ready task below; report actual external blockers with evidence. Do not publicly post, install to a trader phone, record a person, upload their biometric media or deploy to the live host merely to test without applicable authorization. Prepare concrete artifacts before any required deployment decision.

## Product scope: preserve ordinary posting

Default OFF. Existing scheduling, frequency, product selection, shop isolation, grounded captions, hashtags, sound selection, publication idempotency, verification and existing Shorts/Story settings remain unchanged. No LIVE_SESSION work type or one-hour screen reservation. Avatar mode changes the **prepared media**, not the planner or platform transport.

First release is **visual presenter mode**: a consented short seller face clip becomes a tasteful, non-speaking presenter inset in the finished product video. This is a recorded-face feature; do not describe it as trained voice cloning or lip-synced speech. Use the existing platform sound workflow. No voice sample or GPU inference is required to enable this first mode. Use an opaque rounded inset by default rather than requiring AI background removal. Keep actual product image, price, shop and CTA readable; never imply the seller physically holds a product unless the footage does.

A later optional **speaking presenter mode** may use server voice synthesis and lip sync. Keep it separately gated by actual licensed model, seller voice/language and audio-preservation tests. Do not make visual Avatar Ads wait for Kokoro cloning research. Do not advertise speaking-avatar functionality in the initial UI unless implemented and verified. If the owner later requires talking at launch, record that scope change explicitly.

Apply avatar mode to eligible existing video ads only; leave photo posts unchanged. UI says “Add my presenter to video ads.” Don't silently force every existing photo task into video. Preserve current video dimensions, duration and frame rate initially (inspect AmaraMotionScene constants rather than copying obsolete live30 fps requirements).

## Seller setup and state

Use Kotlin for new Android business logic and native setup/settings UI; TypeScript for backend/API/worker orchestration. A minimal existing Flutter settings entry/MethodChannel may open the native Activity; do not move business logic into Dart or rewrite the shell.

States: NOT_SET_UP → CONSENTED → UPLOADING → PROCESSING → PREVIEW_READY → READY, with FAILED and REVOKED. Record shop/seller binding, profile version, consent version, media hashes and owner preview approval durably. Enabled is a separate shop-scoped setting, default false. A client checkbox or backend job success alone cannot make a profile READY.

Setup:

1. Explain that this face clip will appear in the seller's video ads. Obtain explicit consent and confirm current shop/identity.
2. Record a guided10–20 s silent face/gesture clip or import an owned clip, within tested duration/size limits. Recording CAMERA permission is requested in context; microphone recording is unnecessary for silent mode. Do not accidentally retain ambient audio from imported clips.
3. Upload securely to Sanaa; process crop/rotation/loop quality and strip audio/location metadata. Validate decode and identity-bound result.
4. Show a representative finished product-ad preview. Seller chooses position/size from safe presets and approves once.
5. Enable Avatar Ads only after the current profile is READY and preview approved. After setup, scheduled posting remains autonomous within existing rules.

Show a simple toggle, setup/status, preview, replace presenter and delete presenter. OFF needs no confirmation and causes new/unstarted work to use normal ads. It does not delete enrollment. Delete revokes consent, stops pending renders and future avatar publication, clears local assets and requests server deletion with a receipt. Do not promise deletion of videos already published on external platforms; removing those is a separate authorized UI operation.

If a seller switches shop, do not reuse another shop's avatar by display-name matching. Require explicit verified binding and consent. Existing app upgrades/restarts must preserve valid setup and OFF/ON choice; reinstall must not be described as retaining local keys.

## Architecture and integration points

Existing path to preserve:

Soko listing → TikTokProductContent/AmaraAdSpec → normal base creative → optional AvatarAds renderer → immutable BoundTikTokMedia → existing postTikTok/SideEffectRunner → existing verification/logging/downstream sharing.

`WorkExecutor.executeTikTokPost` currently prepares `adFile` through `AccessibilityActions.prepareBoundTikTokAd`, hashes it and later imports the bound file. Introduce a narrow `AdMediaPreparer`/`AvatarAdsCoordinator` seam before irreversible publication binding. Do not first bind a normal file and overwrite it later with an avatar variant.

Prefer Sanaa-side composition of the already-prepared ordinary MP4 plus the seller's processed presenter clip. This preserves existing creative/layout behavior and avoids device inference or a simultaneous decoder/encoder compositor on a low-cost phone. Sanaa worker uses pinned FFmpeg via safe argument arrays, not shell strings. It must return a finished compatible MP4; no on-phone real-time renderer. Video inset placement must use a template-specific safe-area definition from actual existing layouts, not cover price/product/CTA/branding.

Support asynchronous processing and prefetch. Background media preparation takes no screen mutex and has a separate bounded job queue from publication work. Pending avatar jobs must not keep the global device-action mutex occupied while polling an external render. Prefer render-ahead for grounded current candidate creatives; when a due posting opportunity has no valid READY avatar variant, use its normal creative before publication binding. No catch-up burst, no extra post, no retry that replaces an already-bound creative.

Per-item immutable creative identity includes shop, listing, product fingerprint, base-media hash, profile/consent version, avatar mode/layout/version and render version. Separate creative-cache reuse from publication idempotency. Existing `AmaraCreativeLibrary` key lacks these avatar fields; preserve legacy key behavior for OFF and add a versioned avatar namespace. Bind final digest into the existing work payload/effect evidence. Refresh shop identity and relevant content validity after generation and again before dispatch.

Fallback: transient avatar rendering/download failure before final binding selects NORMAL_ONCE for that same work item, records a reason and continues ordinary posting. Later render completion cannot change that decision or create an extra post. If media is already avatar-bound and toggle/profile/consent changes before dispatch, cancel/reconcile that unpublished variant; never mutate its existing binding. If necessary create a safely deduplicated replacement only after proving no prior publication dispatch occurred. After uncertain dispatch, retain exact evidence and use existing reconciliation; never fall back by blindly posting a different file.

Toggle OFF/consent deletion races need final preflight checks. If an avatar post has already been dispatched, record/reconcile its actual outcome; don't claim OFF retroactively withdraws it. Pending downloads/renders carry profile and setting revision so obsolete completions cannot re-enable the mode.

For optional Stories/Shorts, inspect existing behavior before changing anything. A verified source's avatar identity must not silently disappear through a re-render or leak across shops. Reuse the intended source media where the existing path permits; retain its audio/rights policy. Implement and test downstream behavior explicitly, or mark avatar-incompatible downstream work ineligible with a clear status rather than mislabel a normal video as the avatar creative. Do not introduce new downstream publishing features or toggle settings on.

## Ordered implementation tasks

### AA-00 — Establish truthful build baseline and retire canceled scaffolding

Inspect `app/src/main/kotlin/co/sanaa/agent/live/`, its three test files, `services/live-commerce/`, model/evidence manifests and current dirty tree. The reviewed scaffolding has malformed Kotlin, duplicate reservation declarations, in-memory “persistent” state, placeholder cancellation and unsupported validation claims. Confirm with fresh compile/type checks and source review; do not repeat unverified success claims.

Preserve unrelated modified fleet UI/PHP files. Archive confirmed canceled Live-only source/tests outside Android source sets with hashes and a manifest, coordinating with any active agent first; don't use git reset/clean. Remove only verified obsolete references after locating all call sites. Preserve useful independent safety fixes through reviewed patches, not a blanket “require live reservation” guard. Retain old plans as historical, mark the Avatar Ads mission controlling.

Output: cleanly compiling baseline or exact pre-existing failures, archive manifest, current test results. Acceptance: no unfinished Live scaffold breaks the app, no useful existing source is lost, no fabricated model certificate survives as a readiness input.

### AA-01 — Kotlin settings, profile state and consented setup

Create `app/src/main/kotlin/co/sanaa/agent/avatarads/{AvatarAdsSettings.kt,AvatarProfile.kt,AvatarProfileRepository.kt,ui/AvatarAdsActivity.kt,ui/AvatarEnrollmentRecorder.kt}`. Modify `AndroidManifest.xml`, native composition and minimal settings bridge only as needed. Persist state/version with appropriate encryption and shop scope. Read keys through Keystore-backed encryption, not plaintext preferences.

Tests: OFF default, enable blocked before setup/approval, denial/cancel recording, audio stripped, orientation, restart, shop switch, profile replacement, deletion, TalkBack and no main-thread IO. Acceptance: owner can complete consent→upload→preview→enable and toggle OFF without altering normal posting settings.

### AA-02 — Sanaa Avatar Ads API and secure storage

Create a separate coherent service/package under `services/avatar-ads/`; selectively reuse tested infrastructure from the Live scaffold, not its defaults or false validation flags. Define a locked supported Node/TypeScript toolchain, executable HTTP app, own SQL migrations, worker queue, explicit production secret validation and isolated test dependencies. Do not modify the running Laravel host directly. Existing signed Sanaa device/Terminal identity is authority; no client-selected shop privilege. No new TikTok/YouTube API or new device provider beyond existing permitted Sanaa/Groq usage. Visual mode adds only Sanaa network calls.

Write `mission/avatar-ads/openapi.yaml` first, with DTO fixtures. Required operations under `/v1/avatar-ads`:

- `POST /enrollments`: consent/version, scoped bounded upload grant and enrollment ID.
- `POST /enrollments/{id}/complete`: verify bytes/hash/duration; return async job.
- `GET /jobs/{id}`: processing/result/failure; bounded polling.
- `GET /profiles/{id}`: versioned status, safe preview/asset references, readiness metadata.
- `POST /profiles/{id}/approve`: owner preview approval bound to exact version.
- `DELETE /profiles/{id}`: revoke and return deletion receipt.
- `POST /renders`: profile version, authorized listing/fingerprint, base artifact and layout; return idempotent render job. Use upload-grant flow for large base MP4s, never JSON base64.
- `GET /assets/{id}`: short-lived Sanaa-controlled download authorization, digest/size/codec metadata.
- `GET /deletions/{id}`: actual cleanup receipt/status.

Add any required upload renew/complete routes to the actual spec rather than hiding implementation endpoints. Auth on all operations, ownership checks on every ID, Idempotency-Key with body-conflict rejection, optimistic profile revisions, bounded request sizes, stable Problem errors, scoped HTTPS assets and no off-origin redirect. An approval operation must use seller-authorized enrollment control, not trust an arbitrary client READY flag.

Tests: cross-tenant/profile IDs, expired identity/grants, wrong digest, oversized/chunked uploads, duplicate jobs, revoke during render, missing secrets, malformed media, retry/backoff and migration rollback in an isolated environment. No GPU, clone runtime or third-party voice endpoint required for visual mode.

### AA-03 — Finished-MP4 composition worker

Create `services/avatar-ads/src/{workers/composeAd.ts,media/validate.ts,media/layouts.ts,storage/}` and tests. Normalize a silent presenter clip, preserve the base scene/timing, composite into a safe preset area, encode supported H.264 MP4 with compatible pixel format/rotation and faststart. First release preserves existing base duration/fps. Hard final file cap40 MiB, plus separate bounded decoded dimensions/input duration/worker memory/time/disk. Avoid shell injection, remote arbitrary URL fetching and decompression/codec resource attacks.

Return final SHA256, byte length, dimensions, duration, fps, profile/consent and render version, catalogue fingerprint and audio mode `EXISTING_PLATFORM_SOUND`. Never advertise voice or lip sync when silent. Any genuinely synthetic-content disclosure required by the actual platform must be surfaced in a narrow supported publication path, not silently omitted to keep code unchanged.

Tests: portrait/landscape/rotation, inset edge safety on every existing video template, loop seam, photo task bypass, corrupt file, worker crash/duplicate delivery, expired profile, output cap, original visuals/text remain legible. Visual QA checks face crop and natural neutral motion; no fake talking mouth aligned to unrelated music.

### AA-04 — Bounded Android preparation/download and immutable binding

Create `avatarads/{AvatarAdsCoordinator.kt,AvatarAdsApi.kt,AvatarRenderQueue.kt,AvatarAssetStore.kt,AvatarCreativeIdentity.kt}`. Integrate narrowly into `core/work/WorkExecutor.kt`, `actions/AccessibilityActions.kt`, `actions/AmaraCreativeLibrary.kt` and `BoundTikTokMedia` only where necessary. Keep platform actions inside existing transaction boundaries.

Do asynchronous render-ahead outside the global screen mutex. At due publication select valid READY avatar or NORMAL_ONCE; no waiting minutes for rendering while holding device control. Hash streaming downloads, validate MIME/container/duration/size and abort on redirects outside Sanaa. Write temporary files atomically on IO; honor cancellation, profile revocation and owner stop. New temporary avatar staging cap128 MiB, at most one upload/render/download preparation per device initially; account final media in the existing bound-store policy rather than duplicating unbounded caches. Do not reclaim files needed for uncertain effects or downstream work.

Tests: OFF makes zero avatar calls and follows original renderer; ON without READY blocked at settings; ready artifact selected correctly; outage selects normal once; late result discarded; owner/shop/toggle changes; app death at every bind/dispatch boundary; unchanged ordinary cadence/queue limits; no second publication on retry.

### AA-05 — Preserve audio, Stories, Shorts and provenance

Inspect `TikTokSoundSelection.kt`, existing `postTikTok`, `core/shorts/ShortsPublisher.kt`, `ShortsAudioNormalizer.kt`, `ShortsQueue.kt`, and Story execution. Silent presenter mode keeps ordinary sound selection/caption/hashtag behavior. Do not extend original-audio handling unless separately building speaking mode. Ensure immutable avatar/profile/hash metadata survives every enabled existing path and provenance logs identify the actual file used.

Tests: normal sound fixtures unchanged, avatar original video is silent, Story/Shorts source consistency, wrong-shop reuse rejected, source revoked before downstream dispatch, source publication uncertain, no toggles auto-enabled. Platform UI verification cannot independently prove every pixel/audio property: perform decoded-file inspection and authorized draft/manual review as separate evidence, do not overstate caption verification.

### AA-06 — Acceptance, measurement and rollout

Run fresh `./gradlew :app:testDebugUnitTest :app:assembleDebug` plus appropriate lint checks, existing side-effect and evidence-redaction scripts, TypeScript typecheck/unit/API-worker integration and positive/negative OpenAPI fixtures. Record actual environment and pre-existing unrelated failures; never use old results as a fresh pass. Include meaningful tests for regression/races, not tests mirroring the implementation.

Measure active composition/download/post preparation PSS on the connected OPPO, target Amara<400 MiB and separately qualify a3 GB phone before claiming that class. No foreground-service requirement for a six-hour stream. Measure backend queue/render latency and per-ad cost; no8 s live chunk SLA. Ready-media selection must not delay the existing due posting path. Track avatar requested/selected/fallback reason, render timing/digest/version and verified publication outcome using redacted metadata; no face frames, signed URLs, raw voice or credentials in logs.

Roll out disabled by default: private fixture/draft validation → one explicitly enrolled seller on a supported build → three → ten, with actual publishing/deployment authority. Kill switch disables future avatar selection but ordinary posting continues; stop uncertain effects from being reposted. Preserve account/shop data on APK updates and follow the Amara device-recovery skill if installation is authorized. Deliver rollback, deletion/retention policy and measured evidence. Do not claim459 posts independently verified; it is owner-reported existing success.

## Optional speaking mode — separate future acceptance

Only after visual ads are complete: voice enrollment and licensed seller cloning/languages, server lip-sync, one muxed A/V output, explicit original-voice/music mixing policy and platform preview verification. Existing sound selection may drown out or replace narration; this needs a separate tested path, not a silent change to all posts. No runtime/model is “validated” without pinned artifacts and reproducible results. Optional failure must not disable the working visual module.

## Deliverables and honesty

Deliver working Kotlin/TypeScript code, migrations and validated OpenAPI, focused tests, setup/toggle UI, a representative finished MP4 produced from consented fixtures, measured device/backend evidence, modified-file list and rollback instructions. Every ticket has actual status and evidence. Never substitute TODOs, model manifest prose or local previews for implementation. If an external prerequisite blocks real enrollment or deployment, finish independent private work and state the exact remaining gate.

The completion claim is: “Avatar Ads can be set up, preview-approved, enabled and disabled; eligible videos use the seller presenter when ready; normal posting remains unchanged when off or when reversible avatar preparation falls back.” It is not live streaming or a promise of cloned speech in visual mode.
