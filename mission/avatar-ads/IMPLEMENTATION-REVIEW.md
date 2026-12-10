# Avatar Ads pivot — inspected implementation

2026-09-28. Scope: source inspection to prepare a replacement coding-agent prompt. No application code, device configuration, public posts or backend deployment changed. No fresh Gradle/TypeScript build was run in this review. The owner's459 successful posts are user-reported context, not independently counted here.

## Existing integration that should be preserved

- `app/src/main/kotlin/co/sanaa/agent/core/work/WorkExecutor.kt`: TikTok work chooses a grounded Soko offering, checks product fingerprint/shop, binds work payload, calls `prepareBoundTikTokAd`, hashes the resulting file, refreshes shop identity, and publishes through `SideEffectRunner` with verification. Verified TikTok work feeds `ShortsQueue` and optional Story work.
- `actions/AccessibilityActions.kt`: `prepareBoundTikTokAd` uses `AmaraCreativeLibrary`, `AmaraVideoEncoder`/photo renderer and `BoundTikTokMedia`; video ends in the app-private `tiktok-bound-video` store. `postTikTok` imports the already-bound file through FileProvider and runs the existing editor/sound/caption/UI flow.
- `actions/BoundTikTokMedia.kt`: immutable hash-bound publication bytes, atomic binding records,40 MiB per-file limit, bounded store and reclamation checks. Do not replace content under an existing publication key.
- `actions/AmaraCreativeLibrary.kt`: current reuse key includes image URL and ad JSON, not avatar version/profile/layout. Avatar variants need their own identity without invalidating old keys.
- `actions/AmaraVideoEncoder.kt`: ordinary finished MP4 render; hardware AVC and bounded encoding. This is the correct kind of artifact for the new feature. No virtual camera, audio injection, live player or overlay window required.
- `modules/TikTokProductContent.kt`: grounded product/caption/hashtag/fingerprint construction. Preserve its ordinary path and introduce a separate avatar creative identity.
- `core/shorts/ShortsPublisher.kt`, `ShortsQueue.kt`, Story path in WorkExecutor: downstream reuse/export must preserve intended creative and existing audio policy. Story preparation currently calls the normal renderer; do not assume avatar propagation happens automatically.

## Agent additions inspected

Seven new Kotlin source files exist under `live/` (guard, platform certificate, planner/reservations and session state/store/manager) with three test files. They are untracked. No Live references were found in the inspected runtime composition, WorkKind or manifest. These files are nevertheless inside Android source sets and can break compilation even while unused.

They are not a completed working Live module. Examples from source:

- `guard/EffectAdmission.kt`: malformed class declaration/import arrangement, unresolved-looking runtime/type usage and invalid Boolean-return implementation. Its “require active reservation” policy would also be inappropriate as a blanket gate for ordinary avatar posts.
- `session/LiveSessionManager.kt`: invalid function/getter syntax, calls a suspending transition from a non-suspending helper, unresolved/mismatched state types, and epoch cancellation explicitly described as recording intent rather than implementing cancellation.
- `session/LiveSessionStore.kt`: revision getter recursively refers to `revision`; missing/mismatched identifiers and store APIs require correction, not reuse by renaming.
- `planner/DeviceReservationStore.kt` and `planner/LiveSchedule.kt`: duplicate same-package reservation declarations; active reservation is held in memory despite persistence claims. Live reservations are unnecessary for the new feature.
- `platform/PlatformCapability.kt`: empirical discovery remains TODO. That discovery is now out of scope because avatar ads are normal video files.

Backend `services/live-commerce/` currently contains package/configuration/compose/model-manifest scaffolding, not enrollment/render/auth HTTP implementations. `config.ts` has defaults and optional secret fields despite a “runtime validation” comment; it is not production validation. `tsconfig.json` combines CommonJS module output with bundler module resolution and needs a coherent tested setup. No HTTP framework or inference adapter was found in the listed implementation files.

`services/live-commerce/models/manifest.json` and `mission/live-commerce/evidence/model-capabilities.json` claim English/French testing despite pending model hashes/licenses and no linked reproducible reports in the inspected material. Treat those claims as UNVERIFIED pending actual artifacts. Do not carry them into a new product's readiness status.

Unrelated changes also exist in the Laravel fleet UI and a legacy concurrency-test file. Preserve them. No cleanup should overwrite another agent's work or use a broad reset/clean.

## Disposition

Retain the existing posting implementation and its tests. Reuse design concepts for identity, bounded downloads, consent and render-job idempotency only after actual implementation/tests. Archive the canceled, incomplete Live-specific source and tests outside build source sets after recording hashes/references and confirming ownership; do not silently delete unfinished work. Build the new module in `avatarads/` with a separate TypeScript service identity. Do not repair an entire canceled Live system merely to reuse a few DTOs.

See [AGENT-PROMPT.md](AGENT-PROMPT.md) for the controlling replacement mission.
