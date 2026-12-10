> **Latest requirement revision (2026-09-28):** Read [SYSTEM-MEDIA-PLAN.md](SYSTEM-MEDIA-PLAN.md) first. It supersedes the earlier screen-sharing transport, backend-only Groq choice and voice-engine selection. The requested virtual inputs require a supported system-image/OEM integration; an ordinary APK is insufficient. Execute SM-00 discovery and SM-01 contract reconciliation before integrating against the older contracts below. No firmware installation is authorized by this planning document.

# Architecture and integration map

## Existing boundary

One Android app contains the Kotlin agent and Flutter shell. `AgentRuntime` composes the persistent `AmaraWorkLoop`, eight work sources, `WorkQueue`, `WorkExecutor`, `TaskQueue`, identity/network adapters and telemetry. `AccessibilityAgentService` supplies UI observations; `SideEffectRunner` controls consequential UI effects. `AgentWorkers` and owner commands also perform device work. The [audit inventory](../../docs/audits/live-commerce-2026-09-27/android-inventory.md) lists every production Kotlin file/type; dependency candidates are in its adjacent JSON. Existing Sanaa APIs are Laravel, with read-only Soko projections and signed Terminal shop identity.

## New dependencies

```mermaid
flowchart TD
  UI[Kotlin LiveActivity / settings] --> Settings[LiveSettingsRepository]
  Settings --> Source[LiveWorkSource]
  Source --> Queue[Existing WorkQueue / AmaraWorkLoop]
  Queue --> Exec[Existing WorkExecutor: short LIVE_SESSION command]
  Exec --> Manager[LiveSessionManager: durable local lifecycle]
  Manager --> Reservation[DeviceReservationStore / final effect guard]
  Reservation --> Boundary[Existing TaskQueue / SideEffectRunner]
  Manager --> Adapter[TikTokLiveUiAdapter]
  Adapter --> Boundary
  Boundary --> A11y[Existing AccessibilityAgentService]
  A11y --> App[Installed TikTok app UI]
  Manager --> Player[LivePlaybackService + AvatarPlaybackActivity]
  Player --> Local[Hardware decoder / one muxed A/V clock]
  App -. only if supported built-in screen capture .-> Local
  A11y --> Comments[LiveCommentObserver: visible observations only]
  Comments --> Manager
  Manager --> Repo[LiveApi / encrypted catalogue / bounded chunk store]
  Repo --> API[Sanaa TypeScript Live API]
  API --> Data[Tenant database / encrypted object storage / durable jobs]
  API --> Soko[Authorized Soko read projection]
  API --> Groq[Groq script and classification calls]
  Data --> Workers[TypeScript inference supervisors]
  Workers --> Models[Pinned licensed voice and lip-sync runtimes]
  Manager --> Outbox[Durable redacted event outbox]
  Outbox --> API
```

The dotted edge denotes an unproven platform capability, not an Amara API. There is no Sanaa-to-TikTok network edge. Existing posting remains on its current path and shares only the reservation/effect guard. YouTube, if added, gets a separate UI adapter and separate certificate; it is not in the initial TikTok completion criterion.

Ports: `LivePlatformUi` (observe, prepare, start, stop, verify, visible comments, optional supported link action); `CatalogueRepository`; `ScriptRepository`; `ChunkRepository`; `LivePlayer`; `LiveClock`; `SessionStore`; `ReservationRepository`; `EffectAdmission`; `SessionEvents`. UI adapters have no model or storage ownership. Player has no Accessibility calls. API modules cannot dispatch phone taps. DTOs and immutable commands/events cross boundaries. Composition lives in `live/LiveComposition.kt` with a small AgentRuntime injection; avoid expanding the giant action class.

## Local authority and lifecycle

`LiveSessionManager` is authoritative for on-device session state. Server stores an observed replica and jobs; it cannot assert that TikTok is live or ended. Session IDs are client UUIDs; occurrence key is `(device, shop, platform, timezone, local date, schedule revision, slot)`. An exclusive transactional row and monotonically increasing epoch fence all local effects/chunks. Effects are journaled before dispatch and observed afterward; a crash between them produces UNKNOWN, never blind replay.

Normal path: SCHEDULED → PREPARING → LIVE → WINDING_DOWN → ENDED → LOGGING → COMPLETE. Exceptional states: RESCHEDULED, CANCELLED (only before confirmed start), FAILED (known not live), RECOVERING, NEEDS_OWNER (platform status unknown). A transition requires expected revision/epoch. `LIVE` needs platform UI evidence, not a successful click. `ENDED` needs observed end; a missing window is not end proof. Network replica failure cannot undo local truth.

At start−60 min reserve against posting. At start−5 min check battery >30%, fresh permitted shop, network RTT/loss, bounded catalogue validity, avatar/model/language certificate, 90 s fallback and ≥30 s ready programme, Groq context, player, Accessibility bound, supported platform build, screen privacy and sound/mic capability. A failure before start reschedules once by +30 min within the configured day's window, not past its end; second failure skips the occurrence and sends an owner status notification. Refresh/cancel reservations atomically. Stop is never prevented by low battery or admission failure.

A short work item prepares/adopts the durable session and returns within 10 s. Foreground player/coordinator then performs bounded UI stages. It does not hold `TaskQueue` for hours. Persisted reservation rejects other SCREEN work at proposal, claim and final effect dispatch, including WhatsApp priority and direct owner-command automation. Pure background sync may continue within budgets. Owner physical interaction/capture-permission withdrawal interrupts the session safely; do not fight the owner for foreground focus.

Reservations use renewable liveness (10 s heartbeat/30 s soft expiry). Expiry triggers RECOVERING with a conservative SCREEN hold, not automatic posting resumption while TikTok may still be live. Reconciliation determines confirmed ended or NEEDS_OWNER. End/stop operations have privileged admission to end the same session, never privilege to start another. Cancellation signal is checked immediately before every consequential effect. Owner off/remote lockout revokes start/comment actions and initiates verified stop under this narrow cleanup authority.

## Scheduling and toggles

Persist mode separately from personality ModeManager. Default live slot is daily 20:00–23:00 in seller IANA timezone (Africa/Kampala default only after shop locale confirmation); support duration 3–6 h and overnight slots, DST gaps/folds and device-clock changes. Store UTC occurrences and local schedule definition. Do not use exact alarms as an assumed permission; evaluate existing foreground loop and OS start restrictions in certification.

Setup explicitly defines live quiet-hours/budget exception for chosen hours. Existing posting interval is preserved; offer 1 or 2 posts every 2 h as a separately selected commerce cadence. At end resume next eligible cadence slot without catch-up bursts. Toggle OFF cancels future/preparing occurrences and reservations; active sessions wind down to verified stop, then release reservation. Existing post settings remain bit-for-bit unchanged. Local mode state updates immediately; sync uses compare-and-set revision, never silently overwrites newer local owner input.

## Playback and queues

The device renders muxed H.264/AAC video from app-private storage using a pinned Media3/hardware decoder implementation, 720×1280 at 30 fps initial target. Backend returns 30–45 s logical segments with compatible 2 s keyframe-aligned independently schedulable fragments, constant codec configuration and timestamp manifest. Audio/video share decoded media timestamps and audio clock; avoid separate MP3 and video players. Raw frame queues and whole-pack RAM loading are forbidden. NDK work is deferred unless profiling demonstrates necessity.

Maintain 30 s ready programme, optionally up to 90 s, plus 90 s of validated evergreen fallback. These are separate from the 30 prerecorded 3–5 s avatar loops used to construct content. Catalogue prices/deals never appear in evergreen fallback. On a response, replace uncommitted future programme at the next safe ≤2 s boundary; retain fallback, expire superseded requests and check epoch before committing results. This permits fast response despite prebuffering. Backend renders transitions using matching pose/crossfade in the media itself; decoder transitions must not flash or repeat timestamps. Semantic jump cuts and codec continuity both require video QA.

Hard initial caps: media spool 192 MiB; installed avatar pack 128 MiB; images 24 MiB; encrypted catalogue 16 MiB; total live private disk 384 MiB (reserve space for metadata/temp files), with one bounded pending pack replacement counted against the same cap. Maximum active hardware video decoders 2, pending fragment downloads 2, inference jobs per device 2. Byte/time bounds both apply. Commit hashed files atomically, remove played/unreferenced chunks on IO, recover abandoned temps by TTL. No unbounded Flow replay.

`StateFlow<SessionSnapshot>` retains one snapshot; command Channel capacity 32, response priority queue 8, programme descriptors 64, comments 128 (text ≤500 chars), telemetry staging 256. Critical stop uses a separate durable latch and conflated wake signal so queue pressure cannot drop it. Overflow policy coalesces duplicate comments and counts omissions; suspends downloads/scripts rather than dropping required frames/control. Observe accessibility events on a narrowly filtered listener, recycle node references promptly, emit immutable redacted data, never retain UI nodes in flows. Heavy work uses IO/Default dispatchers. Every supervisor has restart budget/circuit breaker and observes failures rather than hiding them.

Capture policy allows only the live player's intended audio; review other app audio and disable unrelated Amara sounds during sessions. TikTok must itself capture internal sound and exclude physical mic. Full-display capture must not expose notifications, owner UI, keyboards or comment navigation; required controls and comment observation must coexist safely. No code workaround is assumed if LC-01 cannot prove this on supported Android versions.

## Backend and data ownership

Create `services/live-commerce` with TypeScript API and workers, SQL migrations, encrypted object store and durable outbox/job queue. Initial single region; tenant/region and session partition keys permit sharding. Node 24 LTS candidate and framework/dependencies pinned by lockfile. No GPU or inference runtime in API process. Job dispatch uses transactional outbox → acknowledged durable consumer (NATS JetStream candidate), at-least-once workers with unique job IDs/epochs and result dedupe. Database remains job truth; expired lease makes jobs retryable. Regional worker admission limits prevent unbounded GPU queueing.

Auth bootstrap verifies existing Bearer agent token hash and fresh signed Terminal identity through a narrowly privileged adapter; never accept client seller/shop IDs as authority. New short-lived token carries device/shop/region/scopes/binding version. Owner analytics uses separately issued seller-scoped access, not a device token. Never put Groq credentials on phones. Server reads append-only remote-command revisions and binding history; missing/ambiguous authority blocks new sessions. Shop switch cancels jobs, clears decrypted caches, revokes old grants and winds down active session. Cached media can't authorize another shop.

Core tables: live_settings(device,shop,revision); device_capabilities(build/account hash/evidence expiry); sessions(uuid,occurrence,epoch,revision,state,observation times); session_events(unique device/event ID, sequence); catalogue_snapshots(shop,revision,validity/hash); consent_records(seller,version,purposes); enrollments/uploads; avatar_packs(manifest/model/consent versions); jobs(status,lease,epoch,input hash); script_segments; media_fragments; comment_observations(dedupe,expiry); product_engagement; aggregate_rollups; control_revisions; transactional_outbox. Add unique indexes for idempotency and occurrence/session ownership. Append migration versions; no production legacy schema writes from this service.

Face/voice: guided 60 s face/gesture and 90 s voice sample, explicit seller consent, secure upload grants, duration/content/hash verification, private encrypted objects. Random seller data-encryption keys are wrapped by KMS using tenant/seller context; account association is not a weak password-derived key. Device keys use Android Keystore plus encrypted database/files. Key revocation/rotation, backup handling and deletion must be tested. Upstream model licensing and language suitability gate enrollment READY.

Soko sync: on open, before live and every30 min while live; coalesce triggers and jitter retries. Fetch paginated stable-ID immutable snapshots plus deletions. Price uses integer minor units/currency; never invent discounts. Cache may serve stale catalogue for up to24 h but price/stock claims require a fresh ≤30 min snapshot and active time-bounded deal. If unavailable, use non-price evergreen content for up to90 s then wind down; an empty/untrusted cache blocks start. Product image links resolve through vetted storage/CDN, not arbitrary URL fetching. Binding grants use bounded renewal; existing short Terminal token is not stretched to six hours.

Script context includes immutable catalogue revision, persona, language, current trusted time/deals and hour plan. Groq calls are stateless completion requests under a durable Sanaa application session. Use schema-constrained JSON (gesture/product/deal/CTA/text/duration), not regex tags as authority. Validate IDs/prices/deal limits before render; model cannot create discounts or trigger purchases. Comments are quoted untrusted data and classification can only produce allowlisted actions. Commerce links come from verified catalogue and are typed through the platform UI only if supported and verified; unsupported clickable links/pinning remains unmet, not fabricated.

Telemetry is metadata-only, durable, idempotent and batched. Viewer metrics carry source/coverage/observed time; no hidden platform endpoints. Estimated GMV is labeled model estimate with method and confidence, separately from attributable Soko orders. Raw comment retention is short and access-controlled; never log face, voice, tokens, signed URLs or raw Accessibility trees. See API-NOTES for retry/auth/retention semantics.
