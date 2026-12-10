# Amara Live Commerce — Phase 1 audit

Audit date: 2026-09-27. Android revision: `60636b4b1a9399db008316277cc5da2993dd7e00`. Android package: `co.sanaa.agent`, version `0.10.77` / 90. Scope: existing architecture, integration readiness, platform feasibility, and available device evidence. **Phase 2 has not started.**

## Verdict

**The existing planning and commerce foundation can be extended, but the proposed live media transport is not implementable as described on ordinary Android 9–12 phones.** Camera2 plus SurfaceTexture cannot publish an application-defined camera into TikTok's camera list. AudioRecord, AudioTrack and MediaProjection do not provide a general facility to replace another application's microphone. NDK code does not grant the missing platform privileges. These are architecture blockers, not implementation tickets that more Kotlin can resolve.

The useful foundation is substantial: a persistent work queue, a shared device-action boundary, verified side-effect transactions, signed shop identity, constrained model output, and an acknowledged telemetry outbox. However, these support bounded tasks, not six-hour sessions. Catalogue storage, lifecycle supervision, scheduling reservations, live comments, biometric media storage, and live metrics require additional design.

No responsible audit can certify the three operating principles yet:

| Principle | Audit result |
|---|---|
| Smooth on a $100 / 3 GB phone | Unproven. One non-streaming 4 GB-class Android 11 device was sampled; no 3 GB media soak exists in this audit. |
| Invisible to the trader | Cannot be unconditional. Initial permissions, seller recordings, account eligibility and some recovery states require the owner. The inspected device currently lacks enabled/bound Accessibility. |
| Scale to 100,000 nodes without architectural change | Unproven. Current direct provider calls, database projections and fleet telemetry are not capacity evidence for live media generation. Peak concurrency and GPU capacity must be explicit. |

## Evidence and limits

Reviewed the Android production source inventory, manifest/build configuration, runtime composition, planner/executor/queue, TikTok posting and comment paths, media encoder, identity/cache paths, network clients, service lifecycle, permissions, logging, and relevant backend integration code. The inventory covers **236 production Kotlin files / 41,686 lines**, with named declarations, internal imports and communication markers. It is not a claim of manual verification of every line or compiler-resolved whole-program analysis.

Artifacts:

- [Every Android production source file and named type](android-inventory.md).
- [Machine-readable inventory and dependency candidates](android-inventory.json). Lexical candidates can include comments/name collisions; use the verified map below for runtime conclusions.
- [Read-only device snapshot, commands and results](device-snapshot.json).
- [Verification results and inspected backend/configuration file hashes](verification.json).
- [Earlier repository audit](../2026-09-27-repository-audit.md), explicitly distinguished below from checks run in this audit.

Backend boundaries inspected:

- `/var/www/cards.sanaa.ug`: actual local Laravel host, API routes, AgentController, AgentEventController and SokoReadRepository. This directory is not a Git checkout; no deployment revision is inferred.
- `amara-intel-staging/`: versioned additions for that host, **not** a standalone backend. Its README documents required host dependencies.
- `/var/www/soko`: repository at `d2ff634d4`; inspected repository guidance and the seller `AmaraIdentityController` supplying Amara's signed identity. This audit is not a general review of every Soko application or payment subsystem.

No app installation, permission change, public post, live broadcast, production API mutation, database migration, deliberate crash, reboot or battery experiment was performed. No claim is made that the running APK is byte-identical to this source solely because its version matches. No GPU inference benchmark or provider quota test was performed.

## 1. Accessibility and TikTok posting

### Service architecture

`services/AccessibilityAgentService.kt` publishes a process-global `instance`. `AccessibilityActions` and related surfaces read its active window and traverse AccessibilityNodeInfo trees. Manifest configuration permits gestures, window content, interactive windows, view IDs and screenshots; on connection the service requests all accessibility event types. The configured event notification timeout is 150 ms.

Events feed `DeviceActivityMonitor`. WhatsApp notification events are parsed, deduplicated over a 30-second window and offered as work in an IO coroutine. TikTok notification events here primarily feed story confirmation. A separate `AgentNotificationListenerService` handles notification-based intake, including own-post TikTok comment notifications. This is **not an implementation of a TikTok LIVE comment stream**.

`AccessibilityActions.kt` is 2,372 lines spanning multiple applications and media preparation. `AgentRuntime.kt` is 778 lines; `AmaraMemory.kt` is 2,378 lines. Direct singleton access and broadly shared state make these central integration hotspots. The small selector, verification and policy helpers are better isolated.

### Posting path actually present

1. `TikTokWorkSource` proposes a durable posting opportunity. `WorkExecutor` prepares the offering, media and publication transaction.
2. `SokoApiClient` supplies authenticated product/service facts. `TikTokProductContent`, ad preparation and `TikTokSkill.generateCaption` use constrained model output and factual copy rules. Captions/descriptions are composed as post text; there is no separate Live script system.
3. `AmaraVideoEncoder` can create a **720 × 1280, 20 fps, 12-second, 3 Mbps H.264** promotional video. It draws frames through Canvas/Bitmap, converts pixels to YUV and submits them to MediaCodec/MediaMuxer. It has an encoding deadline and a 40 MiB output bound. This is offline ad rendering, not a 30 fps streaming camera.
4. `BoundTikTokMedia` binds media to a durable key. A scoped FileProvider URI is shared with TikTok; Amara waits for import and advances observed composer stages.
5. `TikTokSoundSelection` identifies picker rows, selects a track, then checks the attached track in the composer. There are bounded retries and explicit failure stages. Resource IDs are documented against TikTok **46.9.3 and 47.0.3**.
6. Amara locates a unique caption field, uses `ACTION_SET_TEXT`, rereads the field, rechecks package/shop identity and dispatches Post or Drafts through the side-effect boundary.
7. Publication verification checks observed post controls and matching caption. Uncertain effects are retained for review rather than blindly repeated. Story publication uses a separate confirmation path.

Relevant source: [posting implementation](../../../app/src/main/kotlin/co/sanaa/agent/actions/AccessibilityActions.kt), [sound selector](../../../app/src/main/kotlin/co/sanaa/agent/actions/TikTokSoundSelection.kt), [publication checks](../../../app/src/main/kotlin/co/sanaa/agent/actions/TikTokPublicationChecks.kt), [encoder](../../../app/src/main/kotlin/co/sanaa/agent/actions/AmaraVideoEncoder.kt).

### Robustness assessment

Strengths: package/window/bounds checks, ambiguous-target rejection, bounded progress waits, identity revalidation, exact caption checks, durable media binding and uncertainty handling. These reduce incorrect posting and duplicate effects.

Limits: English labels and opaque resource IDs still depend on third-party layouts. Some reversible navigation uses coordinates derived from observed bounds. Local OCR/screenshot support is not proof against every TikTok update; Accessibility screenshots also differ by OS capability. A matching visible caption does not independently prove the exact pixels, audio or backend publication ID. Sound attachment proof does not establish commercial music rights. Existing tests exercise selectors and transaction logic, not every real TikTok screen/version/language.

Own-post comment handling uses notification routes, exact author/text matching, grounded replies and side-effect verification. The routine comment/research source operates on 30-minute buckets. Neither path establishes complete live-comment capture, an 8–10 second response SLA, comment purchase classification, live link delivery or viewer analytics. Fast-scrolling/live custom-rendered content may not expose every comment through Accessibility.

## 2. Planning, queuing and execution

The active autonomous loop is `core/work/AmaraWorkLoop`, composed in `AgentRuntime`. `WorkScheduler` contains contract dependency/freshness helpers; it is not the sole active scheduler. WorkManager workers, owner commands and notification intake also participate.

| Stage | Existing behavior | Live integration consequence |
|---|---|---|
| Wake | Conflated `Channel<WakeReason>`; queue-aware wait up to 30 seconds; network, notification and scheduled wake signals | Fine for opportunity discovery; not a frame clock or fast comment-delivery queue. |
| Sense | Owner presence, screen, battery, battery-temperature-derived thermal state, network, quiet hours, budgets | Live needs continuous media health separate from admission snapshots. |
| Propose | Eight registered work sources; local-first `WorkSource.propose` contract | A new source is a clean entry point; source methods must not do live inference/downloads. |
| Persist | SQLite `amara_work_queue.db`; dedupe keys; 25 pending items per domain; stale work expiry; review/tombstone states | Do not put media chunks into this queue. New enum values also affect persistence and rollback readers. |
| Select | Score incorporates value, learned success, age decay, deadlines, starvation, risk and effort | Highest score alone does not reserve a live window or preempt a running external action safely. |
| Admit | `SafetyGovernor`, `PhoneTimeBudgeter`, owner power/presence, remote pause/lockout, quiet hours, network and availability | Live must preserve these boundaries while introducing explicit resource/session policy. |
| Claim | Default in-flight lease **300 seconds** | Existing long posting tasks already have longer timeouts than the default lease. A live session needs explicit ownership/renewal/reconciliation. |
| Execute | `TaskQueue.withExclusiveDeviceAction` mutex around executor; work-kind timeouts | Holding this mutex for hours would starve other paths that use it. Releasing it without reservations permits screen takeover. |
| Finish | Outcome, queue disposition, activity/journal records, learning and telemetry | Need durable session checkpoints; current item completion is not a live-session state machine. |

Current executor timeouts: default 120 s; inbound reply 180 s; broadcast/Soko audit 240 s; TikTok story 420 s; TikTok post 480 s; YouTube short 600 s. A live kind inheriting the default would be cancelled after two minutes.

`TaskQueue` is an in-memory exclusion mutex, whereas `WorkQueue` is the persistent work database. `AgentWorkers.guarded` also takes the device lock. Long-held exclusion therefore affects more than posting. `WorkExecutorDependencies` provides an interface, but executor code still repeatedly reaches `AgentRuntime.get(context)`, so dependency inversion is incomplete.

### Cadence and scheduling mismatches

- Runtime configuration defaults TikTok posting to **10 minutes**, clamped to 10–480 minutes. A helper constructor has a different default, but runtime injection is authoritative. The current default is not the requested 1–2 posts every two hours.
- `TikTokCadence` persists the next opportunity and settles a new interval after the outcome. Missed work does not intentionally create a burst of catch-up posts. Preserve this behavior.
- Default quiet hours are **22:00–06:30** and shared screen budget **90 minutes/day**. Proposed 20:00–23:00 live sessions cross quiet hours and exceed the shared budget. Separate policy is required; silently changing global limits would alter other modules.
- `ModeManager` currently changes prompt/personality behavior. It does not implement a durable, scheduled operational-mode toggle.
- There is no `LIVE_SESSION` WorkKind, live reservation window, 30-minute live rescheduler or live cancellation state machine.
- A one-hour posting protection window and a five-minute readiness checklist serve different purposes. Admission must also account for already-running posting work crossing the reservation boundary.
- Scheduling must use the seller's configured timezone; the audit host's Europe/Berlin timezone is not a Kampala schedule definition.

## 3. Module boundaries and dependency map

There is one Android application Gradle module plus an embedded Flutter module. Kotlin packages named `modules` are organizational boundaries, not separately enforced Gradle dependency boundaries. JNI currently builds message parsing and action scheduling; it contains no virtual media provider.

All module/service/manager types, including nested types and types declared in differently named files, are indexed in [the full inventory](android-inventory.md). Functional groups:

| Group | Responsibilities and communication |
|---|---|
| MainActivity / Flutter | MethodChannel requests and results; many operations launch IO work and return results on Main. Existing trader UI is Dart, so Kotlin-only new UI requires a deliberate native integration choice. |
| AgentRuntime / configuration | Composition root, singleton lookup, callbacks/lambdas, shared stores; high coupling. |
| Work / workers | WorkSource proposals, SQLite queue, coroutine loop, exclusion mutex, WorkManager schedules and broadcasts. |
| Actions / workflows | App-specific accessibility surfaces, side-effect transaction runner, verifiers and artifact delivery. |
| Commerce / modules | TikTok, WhatsApp, Soko catalogue/edit/inventory, conversations, health, follow-ups, manager orders; mixed direct calls and runtime lookups. |
| Core storage | AmaraMemory, ChatStore, ModuleStateStore, ModuleActivityStore, commitments, outboxes, social/growth/market stores; multiple SQLite/preferences stores. |
| API | OkHttp callbacks bridged to suspend functions, IO calls, model gateway, DNS handling, auth and backend sync. |
| Services / receivers | Android lifecycle callbacks; boot/time broadcasts, notification intake, accessibility events, foreground/overlay services. |
| Permissions | Standard permission/settings intents and OPPO-oriented recovery guidance. |
| Knowledge / market / learning | Connectivity Flow, local evidence and learning callbacks, market data; not a live media data plane. |
| Integrations / certification | Connector grants/revocations, constrained capabilities, evidence and readiness checks. |

Verified current communication map:

```mermaid
flowchart TD
    UI[Flutter UI] <-->|MethodChannel| MA[MainActivity]
    MA --> RT[AgentRuntime]
    BOOT[Boot and time receivers] --> WM[WorkManager workers]
    AS[AgentService] --> RT
    NS[Notification listener] --> IN[Inbound proposers]
    AX[Accessibility service] --> IN
    IN --> WQ[SQLite WorkQueue]
    RT --> LOOP[AmaraWorkLoop]
    SRC[Eight WorkSources] --> LOOP
    LOOP <--> WQ
    LOOP --> GOV[SafetyGovernor and PhoneTimeBudgeter]
    LOOP --> LOCK[TaskQueue device mutex]
    WM --> LOCK
    LOCK --> EX[WorkExecutor and domain handlers]
    EX --> TX[SideEffectRunner and durable receipts]
    TX --> ACT[AccessibilityActions and app surfaces]
    ACT --> AX
    EX --> MODEL[GroqClient and ModelGateway]
    EX --> SOKO[SokoApiClient]
    SOKO --> CARDS[Cards Laravel API]
    CARDS --> PROJ[SokoReadRepository]
    PROJ --> DB[(Soko read-only database connection)]
    TERM[Seller Terminal identity provider] --> RT
    TERM --> ID[Soko signed identity endpoint]
    EX --> LOCAL[Memory, activity and evaluation records]
    TX --> OUT[AgentEventOutbox]
    LOOP --> OUT
    OUT --> SYNC[BackendSync]
    SYNC --> CARDS
    RT --> BUS[RuntimeStatusBus callbacks]
    BUS --> OVER[OverlayService]
    BUS --> MA
```

Flows are used in selected areas, notably connectivity. `RuntimeStatusBus` uses concurrent collections and callback listeners. The core architecture is not uniformly Flow-based. Adding bounded media Flows can be clean, but does not require converting every existing component.

## 4. Backend, identity, cache and logging

### Network and auth

The backend actually inspected is **PHP/Laravel**, not a TypeScript service. New TypeScript APIs need an explicit service boundary and deployment/authentication arrangement in Phase 2; their presence must not be assumed from this prompt.

`BackendSync` uses JSON over OkHttp, device bearer tokens and `X-Amara-Request-ID`. It supports registration/pairing, config/status, shop observation, events, heartbeat, logs, escalation, ad generation and memory snapshots. Server authentication checks a SHA-256 token hash against the device. Several routes authenticate inside controllers rather than through shared route auth middleware; new endpoints must not assume route placement alone provides authentication.

`SokoApiClient` calls **Cards `/api/agent/soko/{resource}`**, not the public Soko seller API. It sends device identity, bearer token and `X-Terminal-Identity`; pagination uses `after_id` and verifies shop continuity across responses/pages. Cards uses `SokoReadRepository` with a `soko_readonly` database connection. This is a strong identity boundary but a direct dependency on Soko's database schema. Actual database grants were not tested.

Signed Terminal assertions include audience, seller/shop IDs and a lifetime of up to 180 seconds. Android verifies RSA signatures and demands refresh before expiry through Terminal's ContentProvider. The backend issuer currently requires exactly one active shop. This must be considered in a six-hour session and future multi-shop onboarding. A copied shop name is not valid identity authority.

`BackendSync` timeouts are connect/read/call 15/45/60 seconds; `SokoApiClient` 15/30/45 seconds. Soko reads run on IO but use blocking `execute()` and do not attach the same explicit coroutine-cancellation hook used by BackendSync. `ModelGateway` supplies bounded retries, schema repair and breaker behavior; **not every API call has a uniform exponential-backoff policy**. Retry safety must distinguish idempotent reads, chunk creation and uncertain external effects.

Config WorkManager sync is scheduled every 12 hours, a loop pulse every 15 minutes, health work every 30 minutes and a commercial cycle every four hours. The foreground watchdog runs every 30 seconds and can invoke health checks every five minutes; heartbeat emission is also gated by configuration and elapsed time. These are multiple recovery/sync mechanisms, not one persistent Groq session.

### Catalogue provenance and cache gaps

Products, services, orders, messages and commerce information come from authenticated Cards projections. Product price/stock/image information is available, but the inspected projection is not a complete versioned deal catalogue. Active promotion validity, revision/tombstones and atomic full-snapshot consistency need contracts.

`SokoCatalogModule` also audits Terminal UI and falls back to authenticated backend reads. It writes `ChatStore.offerings`, keyed operationally by **type + name**, with price, stock, description, source and sync timestamp. That table lacks stable Soko product ID, seller/shop scope, image manifest and active-deal structure. Other product observations in AmaraMemory do have shop-scoping support; these stores must not be conflated.

Consequences: name collisions/renames, deleted products and stale/cross-shop offerings can affect cached conversation context. There is no demonstrated atomic, seller-scoped, encrypted catalogue plus thumbnail cache meeting the requested schema and synchronization cadence. Existing app-private SQLite is not application-level encrypted storage. Existing credential encryption does not encrypt these catalogues or media.

Continuing from cache on sync failure is useful only after a valid cache exists. A first-ever offline session cannot obtain a catalogue from nothing. Offline stock and deal claims also need freshness limits; expired discounts must not continue because playback can continue.

### Logs and digital-map readiness

| Channel | Existing data and delivery |
|---|---|
| Local memory/activity | SQLite actions, outcomes, receipts and module activity; content and operational history. |
| EvaluationJournal | JSONL `{at,event,build_segment,fields,key?}`; key hash; approximately 32 MiB per active file and rolling retained windows. Synchronous append under a lock; not appropriate on a frame/UI hot path. |
| Legacy `/log` | JSON `device_id,module,action,platform,summary,success,escalated,error_message,metadata`; opt-in and redaction gates, but no durable acknowledged delivery guarantee equivalent to events. Metadata needs separate allowlisting. |
| `/heartbeat` | Device/build, uptime, accessibility-bound, pending count, battery/charging/network, remote command revision and control state. Uptime is Android elapsed realtime, not a live-session duration. |
| `/events` | Schema version, event/install/boot IDs, sequence, UTC/monotonic timestamps, binding revision, job/attempt/effect IDs, platform/operation/status, build and bounded facts. |

The event outbox is capped at 10,000 stored events, batches 25 by default, and deletes only acknowledged accepted/duplicate IDs. Rejected rows are retained; capacity can prevent further enqueueing. Server ingestion caps batches at 50 events / 128 KiB, binds events to shop revision, and detects conflicting duplicate identities. These are good patterns for live session telemetry.

However, the server event-type and fact allowlists do not yet define live-session records. There is no inspected live viewer/peak/comment/product-engagement/GMV contract or verified source for those metrics. Missing data must remain unknown, not zero or fabricated. Estimated GMV needs a stated attribution method and separation from verified orders/revenue.

Logging is not uniformly scrubbed: Accessibility service code writes a truncated TikTok notification text to Logcat. Face/voice data must never enter these generic content/log pathways. Detailed diagnostic opt-in, operational reporting and future biometric consent are distinct controls.

## 5. Device performance and stability baseline

Read-only samples were taken from a **TPS450M, Android 11, ARM64, `bengal` platform**, with Linux-reported physical memory 3,822,380 KiB (about 3.65 GiB). This is not the documented OPPO CPH1933 and not a tested 3 GB configuration.

The retained snapshot collection began at `2026-09-27T21:34:18Z`; individual commands ran sequentially, so it is not an atomic snapshot.

| Observation | Result | Meaning |
|---|---|---|
| Amara build | 0.10.77 / 90, targetSdk 36 | Matches repository version labels, not a binary provenance proof. |
| Amara PSS | 98,717 KiB ≈ **96.4 MiB** | Non-streaming point sample. Earlier sample was 98,220 KiB. |
| Amara RSS | 211,876 KiB ≈ **206.9 MiB** | Different accounting from PSS; earlier sample 208,868 KiB. |
| Swap PSS | 515 KiB | Point sample only. |
| Device available memory | 1,975,332 KiB ≈ 1.88 GiB | No inference about six-hour joint TikTok/Amara pressure. |
| Battery | 54%, AC powered, 28.8°C battery sensor | Cannot derive battery drain or unplugged endurance. |
| Foreground service | AgentService running as foreground; overlay and notification listener observed | Process presence is not automation readiness. |
| Battery exemption | Amara on user whitelist | Exemption does not prove OEM survival. |
| Accessibility | `Bound services:{}`, `Enabled services:{}`; Amara shown in button configuration only | **Phone-control service unavailable at sample time.** No cause established; no repair performed. |
| Foreground app | Seller Terminal | No posting or live rendering was active in this sample. |
| UID network counters | Requested procfs source returned no rows | No usable byte baseline; empty output must not be interpreted as zero traffic. |

### What remains unmeasured

- Active posting/rendering peak PSS, RSS, native/graphics buffers and joint TikTok memory pressure.
- Per-session transferred bytes, retries, connection reuse and media upload costs.
- Frame times/jank, codec startup and transition behavior, A/V drift, decoder resource contention.
- Six-hour battery/thermal behavior and real recovery after component/process failure.
- Android 9, 10 and 12 devices, especially 3 GB MediaTek hardware.

Collect those with sampled memory/Perfetto/frame timing, UID-level network accounting including **TikTok's upload UID**, thermal state and battery readings during an explicitly marked posting/rendering session. A six-hour test must include stable networking, bandwidth/jitter impairment, 90-second outages, storage pressure and separate component/process failures. Do not label a unit test or this idle snapshot a successful soak.

### Lifecycle findings

`AgentService` uses `SupervisorJob + Dispatchers.IO` and `START_STICKY`; runtime initialization is moved off Main. Its watchdog checks Accessibility every 30 seconds and can ask the owner to restore it. A SupervisorJob isolates sibling coroutine cancellation; it **does not restart failed child jobs**, restart a killed process, or bind a disabled Accessibility service within three seconds.

`AccessibilityAgentService.onDestroy` clears the singleton but does not cancel its own coroutine scope; the notification service does cancel its scope. Its destruction log says it is attempting rebind, but that method does not implement a rebind operation. This lifecycle asymmetry warrants correction before adding high-volume event work.

The manifest declares AgentService as `dataSync`. Modern OS foreground-service limits also matter because targetSdk is 36: Android 15 introduces background time limits for this type. They are not the cause of the Android 11 snapshot, but preclude treating the existing declaration as a universal perpetual-media-service design. [Android foreground service timeouts](https://developer.android.com/develop/background-work/services/fgs/timeout).

Permission support currently includes standard battery-exemption settings and OPPO-oriented recovery guidance. It does not contain a device-tested Samsung/OPPO/Tecno/Infinix flow matrix. Menu names vary by OS skin/version; an exact manufacturer flow requires a specific model/build. Battery exemption and recording/accessibility permissions require user interaction; installation alone cannot silently grant them.

## 6. Platform and model feasibility blockers

### Camera and audio transport

Android camera enumeration is backed by camera providers/HAL, not an arbitrary app's SurfaceTexture. Camera2 consumes exposed camera devices; a surface is a frame endpoint, not a registration API. For stock Android 9–12, the requested `VirtualCameraService` cannot make its generated frames a universally selectable TikTok camera. This is an architectural inference from the platform/provider boundary. [AOSP camera HAL](https://source.android.com/docs/core/camera/camera3_requests_hal).

AudioPlaybackCapture captures allowed playback after permissions/MediaProjection consent; it does not register PCM as TikTok's microphone. AudioTrack renders audio and AudioRecord captures an input. Playing TTS through the speaker for acoustic recapture would not meet isolated audio, privacy or synchronization requirements. Playback capture is also unavailable on Android 9. [Android capture documentation](https://developer.android.com/media/platform/av-capture), [audio input sharing](https://developer.android.com/media/platform/sharing-audio-input).

The inspected app has no Camera2 recording, AudioRecord input, virtual camera/audio provider or MediaProjection implementation. It lacks CAMERA and RECORD_AUDIO manifest permissions. Its current media processing is file rendering/normalization, with screenshots through Accessibility where available.

A platform-supported broadcast input must be demonstrated before planning the live media implementation. Potential evaluation paths include account-authorized external ingest or a supported broadcast integration; availability for these sellers, regions and accounts has **not** been verified. A custom OS/HAL route would change fleet provisioning and compatibility assumptions substantially. Neither route is silently selected here.

TikTok LIVE eligibility and account access must also be checked per seller. Product links and metrics cannot be assumed available just because ordinary posting works. [TikTok LIVE safety and eligibility](https://www.tiktok.com/safety/en/live-safety-guide).

### Avatar, voice and script assumptions

- Upstream Kokoro documents inference with supplied voices/voice tensors; it does not document the requested workflow of cloning an arbitrary seller from a 90-second recording. Its documented language list includes English/French, not Luganda/Swahili. Cloning and those languages remain separate capability/quality gates. [Kokoro upstream](https://github.com/hexgrad/kokoro).
- Upstream Wav2Lip's published usage terms restrict commercial use of the released research system. Obtain an appropriate commercial license or choose an appropriately licensed alternative before commerce deployment. Its lip-sync function also does not create missing full-body gestures or physically accurate product-holding scenes from a face recording. [Wav2Lip upstream](https://github.com/Rudrabha/Wav2Lip).
- The existing Groq integration makes bounded completion calls and reconstructs messages; it is not a durable provider-side live session. Application-owned context/checkpoints are needed. Groq token streaming ends with each completion; it is not itself a six-hour conversation store. [Groq chat API](https://console.groq.com/docs/api-reference).
- No measured pipeline establishes a 30–45 second finished, lip-synced chunk within eight seconds, including queueing, inference, encoding, transfer and readiness on a constrained phone.
- Server-merged A/V chunks are compatible with a shared timestamp timeline. Independently queueing MP3 and MP4 adds drift/priming/gap hazards. “Frame accurate” boundaries alone cannot hide mismatched poses, lighting or gestures between independently generated assets.

### Internally conflicting guarantees

| Requirement combination | Audit consequence |
|---|---|
| 30-second content buffer + 90 seconds fully offline | Requires additional local fallback content or a larger playable horizon; 30 seconds is insufficient. |
| Phone is broadcaster + complete network loss + stream never pauses | Local playback can continue; upstream delivery cannot. Platform session survival/reconnect is a separate, unguaranteed behavior. |
| 30–45 second chunks + queued 30-second future content + spoken response in 8–10 seconds | Requires interruptible, short transition points and a priority response path. Appending a response behind queued chunks cannot meet the SLA. |
| Any component failure + no stream interruption + restart within 3 seconds | In-process supervision cannot preserve an OS-killed broadcaster or remote platform session. Define recoverable failure classes and measured recovery objectives. |
| Live highest priority + no conflicts with owner controls | Owner stop, lockout and device health still need authority over live automation. |
| Never block on sync + no valid initial cache | Cannot proceed with factual product claims; distinguish a valid stale cache from absent/untrusted data. |
| Warn below 30% + reschedule on any failed checklist item | Battery warning versus admission failure must be resolved explicitly in Phase 2. |
| State sequence ending ENDED → LOGGING | Broadcasting end and logging completion are distinct. Durable retry/failure/cancellation states are missing from the proposed happy path. |

## 7. Risks and integration opportunities

Severity reflects impact on this proposed extension, not a claim that every risk is a reproduced exploit or crash.

| ID | Severity | Finding / existing functionality at risk | Required mitigation or integration opportunity |
|---|---|---|---|
| R01 | Blocker | Stock Android cannot provide requested TikTok camera/mic replacement | Prove a supported ingest path on target accounts/devices before media implementation. |
| R02 | Blocker | Voice cloning/languages, avatar gesture generation and Wav2Lip commercial suitability unproven | Capability, license and sample-quality gates before promising onboarding output. |
| R03 | High | Live task exceeds executor timeout/lease and can monopolize device mutex | Durable session ownership plus resource reservations; retain short atomic effects and control responsiveness. |
| R04 | High | Cadence, quiet hours, shared budget and active owner use conflict with defaults | Explicit seller live policy; preserve posting cadence state, safe cancellation and missed-slot behavior. |
| R05 | High | Name/type cache has no seller/product identity, encryption or invalidation contract | Separate stable-ID, shop-scoped, versioned encrypted cache; preserve authenticated source of truth. |
| R06 | High | Device Accessibility disabled despite foreground process | Establish device readiness independently of service presence; no unattended live claim from a notification alone. |
| R07 | High | No hard recovery guarantee; process/service lifetime is OEM controlled | Scoped supervision, durable checkpoints and measured recovery; never automatically repeat uncertain public effects. |
| R08 | High | Viewer comments are untrusted and live capture may be incomplete | Bounded dedupe queues, event timestamps, source evidence; reuse prompt-injection guards and validate product/deal references. |
| R09 | High | Concurrent rendering/Flutter/TikTok buffers may exceed 3 GB device capacity | Compressed disk buffer, bounded decoder surfaces, joint-process profiling and thermal admission. |
| R10 | High | Seller face/voice need a new data boundary | Explicit seller consent, TLS, tenant-bound authorization, per-seller envelope encryption, rotation/revocation/deletion and redacted diagnostics. Never derive a secret merely from a public account ID. |
| R11 | High | Remote lockout not enforced at every dispatch path | Carry forward existing audit finding; guard the final effect boundary and in-flight transitions before live rollout. |
| R12 | High | Existing backup/config race can lose remote command state | Carry forward staged-backend finding; consistent row locking and concurrency verification. |
| R13 | High | Existing lint compatibility debt | Triage relevant Android 9–12 API usage and declared minSdk 24 support; passing JVM tests do not resolve this. |
| R14 | Medium | TikTok layouts/package variants/locales can drift | Versioned adapters, bounded observation, fail-closed target checks, real device regression matrix. |
| R15 | Medium | Boot receiver lifetime guard can suppress later time-change rescheduling | Repair and verify repeated timezone/clock broadcasts before scheduling live windows. |
| R16 | Medium | Shop-read endpoint mutates binding outside history transaction; fleet UI conflates desired/observed lockout | Preserve binding revisions and label control acknowledgement/freshness accurately. |
| R17 | High | Generic logs lack complete delivery/privacy guarantees; outbox has finite capacity | Separate aggregate live events from content; batch/ack/idempotency, retention and observable overflow. |
| R18 | High | 100,000-node GPU/network/database demand not sized | Model concurrent sessions, media rate, per-language inference, tenant quotas and backpressure before rollout. |

R11–R16 incorporate specific findings from the [earlier repository audit](../2026-09-27-repository-audit.md). Relevant paths remain present; this audit did not reproduce its database race or rerun every reported regression. Existing improvements such as signed shop scope, exact effect verification and token-hash checks must be retained.

### Capacity arithmetic, not benchmarks

At an illustrative 2 Mbps combined media rate, 30 seconds of compressed content is about 7.5 MB and 90 seconds about 22.5 MB, excluding overhead. Conversely, 30 seconds of 720 × 1280 YUV420 frames at 30 fps occupies about **1.24 GB** before decoder/rendering overhead. Raw-frame buffering violates the requested memory envelope.

At **100,000 simultaneously live nodes**, one generated chunk every 30 seconds means approximately **3,333 requests/second**. If each monopolizes one GPU worker for eight seconds, roughly **26,667 concurrent workers** would be needed before redundancy; batching/acceleration must be benchmarked rather than assumed. A 2 Mbps stream per node is **200 Gbps**, or approximately **540 TB over six hours**, for one media delivery leg alone. Phone download plus re-upload increases aggregate traffic. These assumptions are illustrative, not a proposed bitrate or procurement estimate.

This makes concurrent sessions, pre-render reuse, CDN/storage strategy and GPU scheduling architectural inputs. “100,000 registered nodes” is a different load case from “100,000 live simultaneously.”

## 8. Verification and Phase 1 exit

| Check | Result and scope |
|---|---|
| Fresh source side-effect boundary check | PASS: 15 annotated primitives, 236 production Kotlin files. Source structure only. |
| Fresh evidence-redaction check | PASS. Scoped repository evidence check; not proof that all runtime log paths are private. |
| Production file/type inventory | Generated for all 236 Kotlin files, plus imports and communication markers. |
| Existing JVM result artifacts inspected | 197 suites / 1,193 tests, zero failures/errors/skips. **Not rerun in this audit.** |
| Existing lint result artifact inspected | 286 errors / 196 warnings; 283 NewApi issues. **Not a fresh lint run or 286 reproduced crashes.** |
| Device baseline | Read-only build, memory, services, battery, exemption and Accessibility checks; no active posting or live benchmark. |
| Backend validation | Read-only source review; prior report's isolated PHP suite is historical evidence, not a new production integration test. |
| New production code | None. This phase adds audit documentation and evidence only. |

**Phase 1 finding:** extend the existing work/identity/transaction/outbox foundation, but do not commit to the requested virtual camera/audio architecture. The unresolved work is a supported media-ingest feasibility decision, model/license/language validation, and active device/network/thermal measurements. Those limits are explicit; they cannot be filled with estimated success claims.

ADRs, the future-module dependency map, agent-executable implementation tickets, OpenAPI contracts, benchmark acceptance targets and the ten-node rollout plan belong to Phase 2. They are intentionally not represented as completed deliverables before this audit is reported.
