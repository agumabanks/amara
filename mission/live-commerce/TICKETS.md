> **Latest requirement revision (2026-09-28):** Read [SYSTEM-MEDIA-PLAN.md](SYSTEM-MEDIA-PLAN.md) first. It supersedes the earlier screen-sharing transport, backend-only Groq choice and voice-engine selection. The requested virtual inputs require a supported system-image/OEM integration; an ordinary APK is insufficient. Execute SM-00 discovery and SM-01 contract reconciliation before integrating against the older contracts below. No firmware installation is authorized by this planning document.

# Agent-executable implementation tickets

All paths are relative to this repository unless absolute. New paths are intentional. Existing host PHP must be patched in the versioned staging fixture, never live in-place. Each ticket requires a completion record with commit, commands, evidence and remaining gates. A dependency means implementation integration order; mock-port unit development can precede external gate completion. Passing mocks never clears a production gate. LC-04 is a separate required legacy repair track; LC-10B alone is optional.

Start LC-00 → LC-01 capability discovery and LC-02 model discovery. Build the independent safety/session/auth/catalogue foundations while those empirical checks run. Failed platform transport gates prohibit activation, not useful independent work.

## LC-00 — Establish isolated build, contracts and baseline

**Status:** pending. **Dependencies:** none. **Optional:** false.

**Objective:** Establish isolated build, contracts and baseline.

**Files:**
- `services/live-commerce/package.json`
- `services/live-commerce/tsconfig.json`
- `services/live-commerce/package-lock.json`
- `services/live-commerce/compose.test.yaml`
- `services/live-commerce/src/config.ts`
- `services/live-commerce/test/fixtures/`
- `mission/live-commerce/evidence/baseline.json`

**Inputs:** Audit hashes; actual checkout; OpenAPI.

**Outputs:** Locked TypeScript service skeleton; local DB/object/queue fixture; evidence baseline.

**Acceptance:**
- No running Laravel host edits or production DB calls; default flags OFF
- Validate contracts; record current Kotlin tests/lint independently of historical artifacts; no mock advertised as production adapter

**Tests:**
- Boot isolated dependencies and shut them down without touching production
- Reject missing encryption/auth secrets in production config; test offline fixture startup

**Gate:** none.

## LC-01 — Certify Accessibility-only TikTok avatar transport

**Status:** pending. **Dependencies:** LC-00. **Optional:** false.

**Objective:** Certify Accessibility-only TikTok avatar transport.

**Files:**
- `mission/live-commerce/evidence/platform-capabilities.json`
- `mission/live-commerce/evidence/ui-fixtures/`
- `app/src/main/kotlin/co/sanaa/agent/live/platform/PlatformCapability.kt`

**Inputs:** Actual device/account/market/build; DEVICE-READINESS procedure.

**Outputs:** PASS/FAIL/NOT_TESTED certificate for each critical capability; redacted UI fixtures.

**Acceptance:**
- Prove native screen-share/internal sound/mic exclusion, safe simultaneous comments and zero-touch repeat start
- No direct platform traffic/client; no public stream without authorization; failed capability keeps mode unavailable

**Tests:**
- Two complete starts/stops; visible comment read and supported link write; app/notification privacy capture
- Physical mic clap, headset/audio focus/consent withdrawal, device lock and platform update invalidation

**Gate:** Exact device/account and authorized broadcast test required.

## LC-02 — Qualify voice and lip-sync dependencies

**Status:** pending. **Dependencies:** LC-00. **Optional:** false.

**Objective:** Qualify voice and lip-sync dependencies.

**Files:**
- `services/live-commerce/models/manifest.json`
- `services/live-commerce/models/LICENSES.md`
- `services/live-commerce/test/model-qualification/`
- `mission/live-commerce/evidence/model-capabilities.json`

**Inputs:** Seller-authorized test samples or consented synthetic fixtures; upstream licenses.

**Outputs:** Pinned model/runtime hashes, licenses, language capability results and runtime interface spec.

**Acceptance:**
- Every transitive weight/model/artifact licensed for intended commerce use; no assumed Wav2Lip permission
- Actual English/French/Swahili cloning tested; Luganda remains unavailable until demonstrated; no seller data in repo

**Tests:**
- Native speaker evaluation, consent revocation, wrong-speaker isolation
- Cold/warm timings for30/45 s; pose/identity quality; upstream CLI/network boundary

**Gate:** GPU capacity, licensed artifacts and native-language validation.

## LC-03 — Repair Android admission, lifecycle and compatibility debt

**Status:** pending. **Dependencies:** LC-00. **Optional:** false.

**Objective:** Repair Android admission, lifecycle and compatibility debt.

**Files:**
- `app/src/main/kotlin/co/sanaa/agent/core/SideEffectTransaction.kt`
- `app/src/main/kotlin/co/sanaa/agent/core/AutonomyController.kt`
- `app/src/main/kotlin/co/sanaa/agent/core/AgentRuntime.kt`
- `app/src/main/kotlin/co/sanaa/agent/services/AccessibilityAgentService.kt`
- `app/src/main/kotlin/co/sanaa/agent/receivers/BootReceiver.kt`
- `app/src/main/kotlin/co/sanaa/agent/core/work/WorkQueue.kt`
- `app/build.gradle`
- `app/src/main/kotlin/co/sanaa/agent/live/guard/EffectAdmission.kt`
- `app/src/test/kotlin/co/sanaa/agent/live/AdmissionRegressionTest.kt`

**Inputs:** Existing boundary/redaction scripts; audit findings.

**Outputs:** Shared final guard port, safe unknown-kind decode, lifecycle/boot/log fixes; API-level repair commits.

**Acceptance:**
- Guard checks owner, current remote control revision, shop and reservation immediately before effects, including direct commands
- Cancel old accessibility scope on destroy/rebind, remove raw notification logs; repeated time/timezone broadcasts reschedule
- Resolve existing lint errors with real guards/desugaring, no blanket suppression

**Tests:**
- Concurrent remote lockout/owner off while queued effect waits; stop cleanup still works
- Unknown WorkKind old/new DB, repeated boot/time events, service bind/destroy cycles, API24/28/29/32 relevant guarded branches

**Gate:** none.

## LC-04 — Repair legacy backend control and shop-binding races in a versioned fixture

**Status:** pending. **Dependencies:** LC-00. **Optional:** false.

**Objective:** Repair legacy backend control and shop-binding races in a versioned fixture.

**Files:**
- `amara-intel-staging/app/Http/Controllers/Api/AgentController.php`
- `amara-intel-staging/tests/Feature/AgentControlConcurrencyTest.php`
- `mission/live-commerce/evidence/legacy-host-diff.md`

**Inputs:** Actual host/staging drift; read-only copy of host test harness; language exception decision.

**Outputs:** Reviewable PHP maintenance patch with replayable host integration instructions.

**Acceptance:**
- No production-host mutation; lock device row before backup/config merge and preserve concurrent command revisions
- Soko observed-shop update goes through same binding history transaction as observeShop; desired/observed lockout remain distinct
- If PHP exception unavailable, record UNRESOLVED; Live must not trust mutable legacy config for control

**Tests:**
- Concurrent remote command and memory backup; signed shop switch racing reads
- Staging/current pagination parity, desired locked but device not yet acknowledged

**Gate:** Narrow existing PHP maintenance exception and host test fixture; no pretending TS isolation fixes old defect.

## LC-05 — Implement durable on-device session state and stop authority

**Status:** pending. **Dependencies:** LC-03. **Optional:** false.

**Objective:** Implement durable on-device session state and stop authority.

**Files:**
- `app/src/main/kotlin/co/sanaa/agent/live/session/LiveSessionManager.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/session/LiveSessionStore.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/session/LiveSessionModels.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/session/LiveClock.kt`
- `app/src/test/kotlin/co/sanaa/agent/live/SessionStateTest.kt`

**Inputs:** Architecture transition/epoch table; fake clock and UI port.

**Outputs:** Transactional lifecycle, occurrence dedupe, persisted stop latch/reconciliation records.

**Acceptance:**
- LIVE/ENDED require UI evidence; unknown effects enter RECOVERING/NEEDS_OWNER
- Revision/epoch fence stale coroutines and media; stop survives process restart and queue overload

**Tests:**
- Crash at every journal/dispatch/verify boundary; duplicate occurrence and stale epoch
- Clock jumps, reboot boot-ID change, conflicting stop/start, unknown end does not free screen

**Gate:** none.

## LC-06 — Implement live schedules and persistent screen reservations

**Status:** pending. **Dependencies:** LC-05. **Optional:** false.

**Objective:** Implement live schedules and persistent screen reservations.

**Files:**
- `app/src/main/kotlin/co/sanaa/agent/live/planner/LiveSchedule.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/planner/LiveSettingsRepository.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/planner/DeviceReservationStore.kt`
- `app/src/main/kotlin/co/sanaa/agent/core/work/PhoneTimeBudgeter.kt`
- `app/src/main/kotlin/co/sanaa/agent/core/work/SafetyGovernor.kt`
- `app/src/test/kotlin/co/sanaa/agent/live/ScheduleTest.kt`

**Inputs:** Current cadence/quiet-hour/budget semantics; owner live settings.

**Outputs:** Timezone-aware occurrences,1 h preparation reservation, live budget policy.

**Acceptance:**
- Reserve at−60 min, prepare at−5; single+30 min reschedule within window then skip
- No SCREEN claim overlaps live; lease expiry reconciles rather than frees active unknown session
- Toggle off leaves original posting cadence untouched; active off winds down

**Tests:**
- DST gap/fold, Kampala timezone, overnight6 h, phone timezone change
- Two overlapping slots, pending/inflight posting, WA priority collision, toggle roundtrip, no catch-up burst

**Gate:** none.

## LC-07 — Integrate LIVE_SESSION without replacing the planner

**Status:** pending. **Dependencies:** LC-06. **Optional:** false.

**Objective:** Integrate LIVE_SESSION without replacing the planner.

**Files:**
- `app/src/main/kotlin/co/sanaa/agent/live/planner/LiveWorkSource.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/LiveComposition.kt`
- `app/src/main/kotlin/co/sanaa/agent/core/AgentRuntime.kt`
- `app/src/main/kotlin/co/sanaa/agent/core/work/WorkModels.kt`
- `app/src/main/kotlin/co/sanaa/agent/core/work/WorkExecutor.kt`
- `app/src/main/kotlin/co/sanaa/agent/core/work/AmaraWorkLoop.kt`
- `app/src/main/kotlin/co/sanaa/agent/core/work/WorkScorer.kt`
- `app/src/main/kotlin/co/sanaa/agent/core/TaskQueue.kt`
- `app/src/main/kotlin/co/sanaa/agent/workers/AgentWorkers.kt`

**Inputs:** Existing eight work sources and executor dependencies; reservation port.

**Outputs:** Ninth work source, short idempotent dispatch, admission on every UI path.

**Acceptance:**
- Dispatch completes≤10 s and does not hold global mutex for session duration
- No source performs blocking network; lease/timing and enum rollout safe; existing posting pipelines unchanged

**Tests:**
- Run post and live proposals concurrently; all workers/owner direct effects respect final guard
- Repeat claim after crash does not start twice; posting resumes at next eligible time; existing posting regression

**Gate:** none.

## LC-08 — Implement Sanaa authentication, tenant authority and control adapter

**Status:** pending. **Dependencies:** LC-00. **Optional:** false.

**Objective:** Implement Sanaa authentication, tenant authority and control adapter.

**Files:**
- `services/live-commerce/src/auth/`
- `services/live-commerce/src/adapters/legacyIdentity.ts`
- `services/live-commerce/src/adapters/controlLedger.ts`
- `services/live-commerce/migrations/001_identity_controls.sql`
- `services/live-commerce/test/auth.test.ts`

**Inputs:** Existing signed Terminal assertion and agent token hashing; read-only command ledger schema.

**Outputs:** Scoped device/dashboard tokens; revocation/current binding checks; control revision response.

**Acceptance:**
- No client-chosen tenant; short expiry with single-flight refresh; separate dashboard/device audiences
- Live consumes append-only authoritative controls; ambiguous binding fails closed; no secrets in logs

**Tests:**
- Wrong shop/device/audience, expired signature, revoked command, replay, multi-shop account
- Race binding switch vs job admission; time skew; issuer key rotation; database permission denial

**Gate:** none.

## LC-09 — Implement immutable catalogue API and authoritative deals

**Status:** pending. **Dependencies:** LC-08. **Optional:** false.

**Objective:** Implement immutable catalogue API and authoritative deals.

**Files:**
- `services/live-commerce/src/catalogue/`
- `services/live-commerce/src/adapters/sokoRead.ts`
- `services/live-commerce/migrations/002_catalogue.sql`
- `services/live-commerce/test/catalogue.test.ts`

**Inputs:** Existing read-only Soko projection incl pagination; authoritative inventory/deals.

**Outputs:** Snapshot revision, cursor pages, deleted IDs, normalized products/currency/assets.

**Acceptance:**
- Stable product/service IDs; exact money/currency; no hardcoded UGX for all shops
- Snapshot pages consistent under concurrent catalogue update; deals expire server-side; image fetch allowlist

**Tests:**
- 5000 products/pagination/update/delete, wrong shop, negative stock, CDF and UGX
- Absent source deals become none, not generated discounts; image SSRF/oversize rejection

**Gate:** none.

## LC-10 — Build native Kotlin mode settings and consented seller onboarding

**Status:** pending. **Dependencies:** LC-06. **Optional:** false.

**Objective:** Build native Kotlin mode settings and consented seller onboarding.

**Files:**
- `app/src/main/kotlin/co/sanaa/agent/live/ui/LiveActivity.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/ui/EnrollmentRecorder.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/ui/LiveSettingsViewModel.kt`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/res/xml/shortcuts.xml`
- `app/src/main/kotlin/co/sanaa/agent/services/AgentService.kt`

**Inputs:** Schedule settings; recorder/upload port; mode capability status.

**Outputs:** Toggle, days/times, language/persona, status/stop/delete UI;60/90 s recording workflow.

**Acceptance:**
- All new UI Kotlin, responsive IO off Main; runtime CAMERA/RECORD_AUDIO only at recording
- Guided footage explains gesture/product limitations; privacy/consent visible; upload confirms receipt before processing
- Native shortcut/notification opens settings without Dart; no false Ready while capabilities gated

**Tests:**
- Permission deny/revoke, rotate/background recording, low storage, canceled enrollment
- TalkBack labels/focus, progress and retry, toggle during active session, native entry routes

**Gate:** none.

## LC-10B — Optionally expose native settings from existing Flutter navigation

**Status:** pending. **Dependencies:** LC-10. **Optional:** true.

**Objective:** Optionally expose native settings from existing Flutter navigation.

**Files:**
- `mission/live-commerce/evidence/flutter-entry-path.md`
- `app/src/main/kotlin/co/sanaa/agent/MainActivity.kt`
- `flutter_ui/lib/screens/settings/settings_screen.dart`

**Inputs:** Explicit minimal Dart exception; actual Flutter source ownership.

**Outputs:** One settings entry invokes native LiveActivity; no Live logic in Dart.

**Acceptance:**
- Optional; strict Kotlin path remains usable without this ticket; verify the existing settings entry layout before edit

**Tests:**
- MethodChannel launch, back navigation, disabled/unsupported status

**Gate:** Only if owner accepts minimal Dart navigation change.

## LC-11 — Implement encrypted device catalogue/media repositories and sync

**Status:** pending. **Dependencies:** LC-09, LC-10. **Optional:** false.

**Objective:** Implement encrypted device catalogue/media repositories and sync.

**Files:**
- `app/src/main/kotlin/co/sanaa/agent/live/data/LiveApi.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/data/SokoSyncManager.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/data/EncryptedCatalogueStore.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/data/ChunkStore.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/data/LiveKeyStore.kt`
- `app/build.gradle`

**Inputs:** OpenAPI; Keystore; scoped identity; data caps.

**Outputs:** Bounded encrypted stable-ID cache, resumable hashed media download, on-open/pre-live/30 min sync.

**Acceptance:**
- Atomic snapshot swap; same trigger coalesced; per-shop keys and delete on switch
- Retry with jitter/deadlines; no rawframe buffering; cap byte/time concurrently; cached facts obey freshness

**Tests:**
- Offline with valid/stale/empty cache, tombstones, rotated key, disk full, corrupt hash
- Partial/resumed upload/download, size lie, canceled session, cache migration, main-thread StrictMode

**Gate:** none.

## LC-12 — Implement consent, encrypted media uploads and pack jobs

**Status:** pending. **Dependencies:** LC-08. **Optional:** false.

**Objective:** Implement consent, encrypted media uploads and pack jobs.

**Files:**
- `services/live-commerce/src/enrollment/`
- `services/live-commerce/src/storage/`
- `services/live-commerce/src/jobs/`
- `services/live-commerce/migrations/003_media_jobs.sql`
- `services/live-commerce/test/enrollment.test.ts`

**Inputs:** OpenAPI, KMS/object store/test fixtures.

**Outputs:** Enrollment state, scoped upload grants, complete/hash validation, job outbox, delete receipt.

**Acceptance:**
- Per-seller encryption context; max sizes/duration/codecs validated; no raw samples logged
- Consent version gates model jobs; replay-safe complete and transactional dispatch

**Tests:**
- Cross-tenant signedURL/object traversal, MIME lie, oversized/chunked upload, archive bomb
- Worker retries, revoked consent midupload, storage outage, deletion and backup expiry

**Gate:** none.

## LC-13 — Implement seller voice inference adapter

**Status:** pending. **Dependencies:** LC-02, LC-12. **Optional:** false.

**Objective:** Implement seller voice inference adapter.

**Files:**
- `services/live-commerce/src/workers/voiceWorker.ts`
- `services/live-commerce/src/inference/VoiceAdapter.ts`
- `services/live-commerce/src/inference/chatterbox.ts`
- `services/live-commerce/test/voice.test.ts`

**Inputs:** Pinned runtime protocol and language certificate; consented reference audio.

**Outputs:** Isolated seller voice model/reference and TTS output with timing metadata.

**Acceptance:**
- No invented Kokoro clone endpoint; actual runtime integration; resources killed on deadline
- Seller/language compatibility checked; model objects encrypted and cannot cross tenant

**Tests:**
- Two sellers concurrently, consent revoked, malformed text, extreme duration
- Real licensed sample end-to-end, missing language/model, GPU OOM/retry/dedupe

**Gate:** LC-02 model certificate; unit tests can run before actual GPU qualification.

## LC-14 — Implement avatar packs and lip-synced fragment generation

**Status:** pending. **Dependencies:** LC-13. **Optional:** false.

**Objective:** Implement avatar packs and lip-synced fragment generation.

**Files:**
- `services/live-commerce/src/workers/avatarWorker.ts`
- `services/live-commerce/src/workers/chunkWorker.ts`
- `services/live-commerce/src/inference/LipSyncAdapter.ts`
- `services/live-commerce/src/media/manifest.ts`
- `services/live-commerce/src/media/encode.ts`
- `services/live-commerce/test/chunks.test.ts`

**Inputs:** Guided footage; approved voice outputs; pinned MuseTalk candidate.

**Outputs:** 30 validated3–5 s loops; muxed30–45 s segments and2 s boundary fragments with signed manifests.

**Acceptance:**
- Compatible codec/timestamps and validated duration/hashes; full chunk timing measured
- Actual gesture footage/product truthfulness; priority response jobs cancel stale uncommitted render; no shell text interpolation

**Tests:**
- Cut/flash/PTS/encoder delay/phase continuity checks, transition visual QA
- Corrupt input, partial object commit, stale epoch, cold/warm parallel GPU timing

**Gate:** Real licensed inference integration/quality/latency required for readiness.

## LC-15 — Implement bounded native avatar playback and synchronized audio

**Status:** pending. **Dependencies:** LC-11, LC-14. **Optional:** false.

**Objective:** Implement bounded native avatar playback and synchronized audio.

**Files:**
- `app/src/main/kotlin/co/sanaa/agent/live/media/LivePlaybackService.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/media/AvatarPlaybackActivity.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/media/AvatarEngine.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/media/AudioEngine.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/media/PlaybackSupervisor.kt`
- `app/src/main/AndroidManifest.xml`
- `app/src/androidTest/kotlin/co/sanaa/agent/live/PlaybackSoakTest.kt`

**Inputs:** Compatible media manifests; local failure fixtures; architecture budgets.

**Outputs:** Hardware muxed player, safe interrupt/loop boundary, fallback and thermal policy.

**Acceptance:**
- Foreground mediaPlayback service for actual playback; no virtual input claims
- ≤2 decoders, disk/RAM caps;30 fps and≤80 ms drift target; safe audio capture policy
- Audio engine uses shared muxed clock, physical mic unused by Amara during live

**Tests:**
- Six-hour local loop/interrupt drift; codec reset, memory pressure, thermal degradation
- Sanaa disconnect90 s, late/corrupt chunk, seek/decode fail, Bluetooth/audio focus, format transition

**Gate:** none.

## LC-16 — Implement certified TikTok Accessibility lifecycle adapter

**Status:** pending. **Dependencies:** LC-01, LC-07, LC-15. **Optional:** false.

**Objective:** Implement certified TikTok Accessibility lifecycle adapter.

**Files:**
- `app/src/main/kotlin/co/sanaa/agent/live/platform/LivePlatformUi.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/platform/TikTokLiveUiAdapter.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/platform/TikTokLiveSelectors.kt`
- `app/src/main/kotlin/co/sanaa/agent/services/AccessibilityAgentService.kt`
- `app/src/test/kotlin/co/sanaa/agent/live/TikTokLiveUiTest.kt`

**Inputs:** Capability certificate and redacted UI fixtures; existing SideEffectRunner.

**Outputs:** UI-only prepare/start/observe/end with capability allowlist and verified effects.

**Acceptance:**
- Ambiguous/changed UI fails closed; no absolute blind taps or platform HTTP clients
- LIVE and ENDED confirmed; internal sound/mic controls reverified; no capture/privacy regression
- Owner stop/remote lockout always interrupts start pipeline; unknown state retained

**Tests:**
- Version/locale/tree mismatch, duplicate start, popup, missing screen-share/audio control
- Crash between tap and proof; owner interaction, app update mid-live, stop timeout

**Gate:** LC-01 critical capabilities must PASS for production adapter activation.

## LC-17 — Implement grounded Groq session planning and priority scripts

**Status:** pending. **Dependencies:** LC-09, LC-12. **Optional:** false.

**Objective:** Implement grounded Groq session planning and priority scripts.

**Files:**
- `services/live-commerce/src/script/LiveScriptEngine.ts`
- `services/live-commerce/src/script/ScriptValidator.ts`
- `services/live-commerce/src/script/GroqAdapter.ts`
- `services/live-commerce/test/script.test.ts`
- `app/src/main/kotlin/co/sanaa/agent/live/script/LiveScriptCoordinator.kt`

**Inputs:** Catalogue/persona/time/deals/hour plan; schema and token budgets.

**Outputs:** Durable bounded context; validated gesture/product/deal/CTA; interrupt queue.

**Acceptance:**
- Provider API key backend-only; no assumed persistent Groq socket session
- Never invent price/stock/discount; stale jobs fenced; authoritative deals revalidated at playback
- Replace future programme at≤2 s safe boundary while preserving fallback

**Tests:**
- Prompt injection via product/comment, hallucinated SKU/discount, expired deal
- 429/timeouts, context growth6 h, token budgets, multilingual output, response priority under saturation

**Gate:** none.

## LC-18 — Implement observed live comments and verified UI responses

**Status:** pending. **Dependencies:** LC-16, LC-17. **Optional:** false.

**Objective:** Implement observed live comments and verified UI responses.

**Files:**
- `app/src/main/kotlin/co/sanaa/agent/live/comments/LiveCommentObserver.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/comments/CommentQueue.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/comments/LiveReplyCoordinator.kt`
- `services/live-commerce/src/comments/`
- `services/live-commerce/test/comments.test.ts`

**Inputs:** Simultaneous safe-comment-access certificate; six allowed classes.

**Outputs:** Deduped sampled observations, classification, priority speech, supported link effects and engagement reorder.

**Acceptance:**
- Capture only accessible actual live UI; retain gap/coverage metrics; never pretend complete hidden feed
- Product/price/intention grounded; spam/hostile ignored; comment reply/link through guarded verified UI only
- Purchase intent does not place an order or mint a deal; no raw comments in logs

**Tests:**
- Duplicate/fast scroll/reused text/node ordering, 128queue overflow, invisible comments
- Prompt injection, hostile batch, language mix, wrong product link, reply verification ambiguity
- Receiver-side response latency incl platform delay; playback/privacy while typing

**Gate:** Safe simultaneous visibility and actual link behavior must be demonstrated.

## LC-19 — Implement session telemetry and durable log sync

**Status:** pending. **Dependencies:** LC-05, LC-08. **Optional:** false.

**Objective:** Implement session telemetry and durable log sync.

**Files:**
- `app/src/main/kotlin/co/sanaa/agent/live/telemetry/LiveEventOutbox.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/telemetry/SessionSummary.kt`
- `services/live-commerce/src/events/`
- `services/live-commerce/migrations/004_events.sql`
- `services/live-commerce/test/events.test.ts`

**Inputs:** Existing outbox/event conventions; API schemas.

**Outputs:** Metadata-only bounded spool/batch ACK, digital map session records.

**Acceptance:**
- No reuse of legacy event allowlist without schema migration; accepted/duplicate ACK only
- Null unavailable metrics; observed peak labeled lower bound; estimate GMV explicitly labeled
- All state changes/API outcomes/errors logged asynchronously and redacted

**Tests:**
- Out-of-order sequence, duplicate batch, partial rejection, server500, spool full
- Six-hour summary/timeclock discontinuity, no face/voice/token/commentbody in logs

**Gate:** none.

## LC-20 — Implement bounded supervision and recovery reconciliation

**Status:** pending. **Dependencies:** LC-15, LC-16, LC-19. **Optional:** false.

**Objective:** Implement bounded supervision and recovery reconciliation.

**Files:**
- `app/src/main/kotlin/co/sanaa/agent/live/session/LiveRecovery.kt`
- `app/src/main/kotlin/co/sanaa/agent/live/session/LiveSupervisor.kt`
- `services/live-commerce/src/jobs/recovery.ts`
- `app/src/test/kotlin/co/sanaa/agent/live/RecoveryTest.kt`

**Inputs:** Persisted epochs/leases/control revisions; component failures.

**Outputs:** Restart budgets/circuit breakers, player fallback, platform reconciliation and reschedule logic.

**Acceptance:**
- Restart eligible internal child≤3 s; unknown UI blocks conflicting work
- Sanaa outage distinct from full internet outage; no universal OS restart guarantee
- Complete stop cleanup, logs and reservation release only under confirmed conditions

**Tests:**
- Parser/download/script fail, player crash, process kill, OS FGS denial, reboot
- TikTok crash, network partition, expired identity, stalled UI stop, queue saturation, battery<30 prestart

**Gate:** none.

## LC-21 — Complete privacy, deletion and cross-tenant security verification

**Status:** pending. **Dependencies:** LC-11, LC-12, LC-18, LC-19. **Optional:** false.

**Objective:** Complete privacy, deletion and cross-tenant security verification.

**Files:**
- `services/live-commerce/src/privacy/`
- `services/live-commerce/test/security/`
- `app/src/main/kotlin/co/sanaa/agent/live/privacy/LivePrivacy.kt`
- `mission/live-commerce/evidence/security-report.md`

**Inputs:** Consent/retention contracts; capture fixtures; keys.

**Outputs:** Deletion flow, revocation receipts and security tests.

**Acceptance:**
- Biometric models/data only seller purpose; no untrusted URL/shell/model effect execution
- Screen/mic leakage tests pass; backups and temp caches addressed; grants revoked promptly

**Tests:**
- Adversarial tenant IDs, stolen expired URL, keyrotation/offline deletion, APK backup inspection
- Notification/private-app/comment input exposure during capture; raw-log scanner; batch retention expiry

**Gate:** none.

## LC-22 — Implement Soko-facing analytics API

**Status:** pending. **Dependencies:** LC-09, LC-19. **Optional:** false.

**Objective:** Implement Soko-facing analytics API.

**Files:**
- `services/live-commerce/src/analytics/`
- `services/live-commerce/migrations/005_rollups.sql`
- `services/live-commerce/test/analytics.test.ts`

**Inputs:** Session observations + authorized Soko order attribution.

**Outputs:** Tenant dashboard endpoints and regional network aggregates with retention.

**Acceptance:**
- Duration/viewers/comments/products/engagement/estimate vs verified GMV available with provenance
- Never sum currencies or infer orders from intent; owner scope required for seller analytics

**Tests:**
- Late/replayed events, partial metrics, disconnected device, multiple currencies
- Verified order attribution dedupe/reversal, cross-shop dashboard request

**Gate:** none.

## LC-23 — Run contract and existing-functionality regression gates

**Status:** pending. **Dependencies:** LC-07, LC-08, LC-11, LC-17, LC-19, LC-22. **Optional:** false.

**Objective:** Run contract and existing-functionality regression gates.

**Files:**
- `services/live-commerce/test/contracts/`
- `app/src/test/kotlin/co/sanaa/agent/live/ContractFixtureTest.kt`
- `mission/live-commerce/tools/check-package.py`
- `mission/live-commerce/evidence/ci-report.json`

**Inputs:** OpenAPI sharedfixtures; audit baseline and existing scripts.

**Outputs:** Fresh build/lint/JVM/API integration/security reports; DTO compatibility fixtures.

**Acceptance:**
- Run side-effect and evidence-redaction scripts; compile and relevant tests pass
- No new main-thread work, no direct platform clients; unknown-kind rollback compatibility tested
- Old lint reports cannot be cited as new runs; no suppression to hide defect

**Tests:**
- Gradle testDebugUnitTest/assembleDebug/lintDebug in compatible environment
- TS typecheck/unit/integration; validate example responses and error cases; inspect dependency/network policy

**Gate:** none.

## LC-24 — Certify device readiness and OEM enrollment flows

**Status:** pending. **Dependencies:** LC-03, LC-10. **Optional:** false.

**Objective:** Certify device readiness and OEM enrollment flows.

**Files:**
- `mission/live-commerce/evidence/devices/`
- `mission/live-commerce/runbooks/oem/`

**Inputs:** Device recovery skill; physical OEM/OS cohorts; DEVICE-READINESS fields.

**Outputs:** Exact per-build Samsung/OPPO/Tecno/Infinix runbooks and signed evidence records.

**Acceptance:**
- Accessibility enabled AND bound not crashed; appropriate notifications/background operation
- No data loss or protected-setting bypass; exact-menu uncertainty remains until actually observed

**Tests:**
- Upgrade preserving keys/data, reboot, overnight idle, clock/timezone update
- Accessibility service drop/restore through visible settings, power-save/OEM process pressure

**Gate:** Target physical devices and owner-visible permission setup.

## LC-25 — Measure original promises and fleet cost/capacity

**Status:** pending. **Dependencies:** LC-02, LC-18, LC-20, LC-21, LC-23, LC-24. **Optional:** false.

**Objective:** Measure original promises and fleet cost/capacity.

**Files:**
- `mission/live-commerce/benchmarks/`
- `mission/live-commerce/evidence/performance.json`
- `mission/live-commerce/evidence/capacity-cost.csv`

**Inputs:** PERFORMANCE targets; authorized fixtures/accounts and actual GPUs/devices.

**Outputs:** Six-hour traces, drift/latency distributions, data/battery/thermal/memory, cost and load model.

**Acceptance:**
- Real3 GB Android9–12 profile evidence or explicit unsupported result; no synthetic substitute
- Measure worst concurrent demand and GPU admission queue; attach failure matrix
- Every original promise PASS/FAIL/UNTESTED, never waived silently

**Tests:**
- 6 h live+comment+sync workload,90 s Sanaa outage and separate uplink outage
- 100k registered load;1/10/100% concurrent capacity calculations backed by measured perworker throughput

**Gate:** Physical/GPU/platform test resources and any public-test authorization.

## LC-26 — Ship a controlled1→3→10-node pilot

**Status:** pending. **Dependencies:** LC-25. **Optional:** false.

**Objective:** Ship a controlled1→3→10-node pilot.

**Files:**
- `mission/live-commerce/evidence/pilot/`
- `mission/live-commerce/runbooks/rollback.md`
- `services/live-commerce/src/flags/`

**Inputs:** ROLLOUT gates, concrete APK/service artifacts and installation plan.

**Outputs:** Per-node enrollment, admission allowlist/kill switch, pilot incident/metric report.

**Acceptance:**
- All critical gates passed; deploy only with existing or explicit action authorization
- No new starts on unsupported builds; stop reconciliation before downgrade; prior post cadence restored

**Tests:**
- Kill switch during start/live, unknown effect, oldAPK queue compatibility
- Pilot stage durations and safety halt criteria, rollback rehearsal on nonproduction node

**Gate:** Deployment/public LIVE authority and successful qualification.

## LC-27 — Deliver final evidence and close only proven requirements

**Status:** pending. **Dependencies:** LC-26. **Optional:** false.

**Objective:** Deliver final evidence and close only proven requirements.

**Files:**
- `mission/live-commerce/evidence/completion.json`
- `mission/live-commerce/requirements.json`
- `mission/live-commerce/BLOCKERS.md`
- `mission/live-commerce/AGENT-PROMPT.md`

**Inputs:** All ticket/incident/test artifacts; optional maintenance status.

**Outputs:** Reviewable implementation summary, API/deploy/rollback docs, unresolved requirement list.

**Acceptance:**
- Every completion assertion linked to actual evidence and revision; no open critical gate claimed fixed
- Explicitly report LC-04 if unrepaired; optional LC-10B does not imply missing primary native settings

**Tests:**
- Cross-check ticket DAG/links/schema hashes, final audit vs installed artifacts; reviewer can replay tests

**Gate:** none.
