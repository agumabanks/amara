# Revised mission: real system camera/audio inputs, UI-only platform control

2026-09-28. This revision follows the owner's latest diagram. It supersedes the screen-sharing transport in the earlier plan. It is a design and execution plan, not evidence that a compatible system image, virtual inputs or voice cloning already exist. Other app/backend files now present in the workspace were not changed or verified by this revision.

## Exact outcome and mandatory deployment assumption

Amara supplies generated camera frames and microphone audio; the installed TikTok/YouTube apps perform their normal broadcast. Accessibility operates their UI. The physical camera and microphone must not supply any samples during the armed live session. The platform UI remains on screen, so comment observation does not require leaving an avatar playback screen. Replay publishing is a separate verified UI transaction after LIVE ends.

This requires **Amara APK + a provisioned Android system media integration + Sanaa backend**. A normal APK cannot register a camera through Camera2 or make AudioTrack into another application's microphone. The system integration must be delivered by an OEM or a supported, maintainable device-specific Android image with the relevant camera/audio framework and HAL changes. Installing an APK as a system app alone is insufficient. Device-owner management alone is insufficient. Merely unlocking/rooting a phone is not the implementation.

This plan specifies that route; it does not assume the owner has already approved replacing phone firmware. No unlocking, flashing, wiping, verified-boot changes or procurement occurs under this planning task. System-image build rights, vendor compatibility, recovery and signing must be established before hardware deployment. If stock arbitrary phones with APK-only installation are mandatory, this exact input architecture is unavailable and must be reported as blocked, not replaced with screen sharing.

## Network boundary

Interpret “two external calls” as **two allowed API destinations**, not exactly two requests over a six-hour session:

1. Amara → Groq: one text completion request per next script/response opportunity, including bounded shop context and current session state. No platform credentials or media sent. Full context size, token rate and cost must be measured; fractions of a cent are not guaranteed.
2. Amara → Sanaa: enrollment, catalogue, media generation/download, identity/control and telemetry. A media request submits validated script text/context and returns a job or completed MP3/video manifest. All assets are served from Sanaa-controlled origins. No third-party analytics/CDN redirects or model endpoints on the phone.

TikTok and YouTube themselves still use the internet to upload broadcasts. “Zero platform API” means Amara and Sanaa implement no platform HTTP/SDK/RTMP/socket integrations; it cannot mean the installed platform apps make no network connections. Android Binder/Camera2/audio interfaces are local platform calls, not external service APIs.

Direct Groq requires an actual supported credential arrangement: owner-provided restricted credential in Keystore, or a provider-supported short-lived credential established during integration. Never embed a fleet Groq key in the APK, invent temporary Groq tokens, or distribute the server's master secret. If no acceptable direct-device credential mechanism exists, record a blocker; proxying through Sanaa is possible but changes the requested direct-call topology and needs explicit agreement. Sanaa validates device-submitted script facts and authorization again before synthesis. One request per chunk can classify an attached batch and return structured text, gesture, product and reply decisions together; retries and future chunks are still additional calls.

## Dependency map

```mermaid
flowchart TD
  Planner[Existing planner + LiveWorkSource] --> Manager[Kotlin LiveSessionManager]
  Manager --> UI[Existing Accessibility / SideEffectRunner]
  UI --> Apps[Installed TikTok or YouTube UI]
  Manager --> Script[Kotlin GroqScriptEngine]
  Script --> Groq[Groq text API]
  Manager --> Sanaa[Sanaa TypeScript API]
  Sanaa --> Models[Kokoro voice qualification + licensed lip-sync workers]
  Sanaa --> Media[MP3 + video + timing manifest]
  Media --> Decode[Kotlin AvatarEngine / hardware decode / PCM decoder]
  Decode --> Bridge[Kotlin client + native buffer bridge]
  Bridge --> Broker[Privileged system MediaBroker]
  Broker --> Camera[Camera provider / framework integration]
  Broker --> Audio[Audio policy / input HAL integration]
  Camera --> Apps
  Audio --> Apps
  UI --> Comments[Observed live comments]
  Comments --> Script
  Manager --> Replay[Verified end then replay publication UI]
```

System integration is C++/platform build configuration and, where required by the selected framework branch, existing framework-language maintenance. Android app logic remains Kotlin; backend remains TypeScript. Native HAL services are platform components, not NDK code inside an APK that somehow obtains system privileges. The original Kotlin/NDK allowance does not eliminate platform-build integration work. Any unavoidable framework Java changes must be identified and reviewed as a language-scope exception before implementation.

## Camera implementation

Build an Android-version-appropriate camera provider/HAL and its vendor/system registration. Android 9–12 implementations must match that device's interfaces; do not apply newer AIDL-only examples indiscriminately. Implement enumeration, stream negotiation, request/result callbacks, frame numbers, metadata, shutter timestamps, fences, buffer ownership, flush/reconfigure and error behavior. Advertise only supported formats, resolutions and capabilities. Cover the Camera1 compatibility path if the tested platform app uses it.

An additional camera ID is **not enough**: TikTok may select only its usual front/back cameras and expose no arbitrary camera picker. First test unmodified app selection. If it ignores the new camera, the engineered system route must present the synthetic stream through the camera-facing configuration actually used on this dedicated device, with explicit session-scoped framework routing if required. Camera HAL alone may not receive sufficient caller identity for per-app policy; authorize the client at the framework/broker boundary using OS-verified UID/package/signing identity, not an app-supplied string. Device-specific mapping must be proven, not assumed.

Camera2 is the consumer interface seen by platform apps. Amara's `VirtualCameraService` is the producer/controller client of this system implementation. The normal platform flip/front-camera control can select the supported synthetic facing; do not invent a visible “Amara camera” dropdown when the platform offers none. This preserves the desired media result but changes the literal UI step if no such picker exists.

While armed, deny physical camera fallback for protected platform capture sessions, including camera switches/reopens. When input underruns, present the bounded fallback frame sequence with advancing timestamps. If the system provider dies, the consumer may receive an error and stop LIVE; never claim three-second restart necessarily preserves the platform capture handle.

## Audio implementation

Create an input stream backed by Amara PCM, routed by system audio policy/framework to the intended platform recorder. Registering an input device alone does not force an unmodified app to choose it. Qualify DEFAULT, MIC, CAMCORDER and VOICE_COMMUNICATION use cases actually requested; account for sample-rate/channel negotiation, AudioRecord/AAudio paths, buffering, timestamps and processing effects.

The system layer supplies decoded voice directly; loudspeaker playback is not the transport. A speaker-to-physical-mic loop is not an acceptable fallback. While armed, never mix physical microphone samples into protected live inputs. Test route changes, Bluetooth/headsets, platform reopens and competing apps. Emergency/telephony behavior is handled by terminating or safely suspending Live rather than altering emergency audio globally. Restoration outside the session must be explicit and tested.

Use a shared monotonic media timeline. Decode the returned MP3 with encoder-delay/padding compensation; video frames reference the same presentation origin. Prefer backend-generated muxed timing as the canonical alignment, while retaining the requested separate MP3 asset. If MP3 metadata cannot establish alignment, fix the media contract; do not start two independent players and hope their clocks match. Bounded drift correction adjusts pacing/resampling against measured capture timestamps, without discontinuities; receiver-side lip sync must still remain within80 ms in the six-hour test.

## Local IPC contract

Versioned privileged Binder service: `beginSession(sessionId, epoch, targetIdentity, format)`, `submitVideo(bufferHandle, ptsUs, frameId, fence)`, `submitAudio(sharedMemoryHandle, offset, frames, ptsUs)`, `getHealth()`, `endSession(sessionId, epoch)` and death/health callback. These are proposed interfaces to implement, not existing Android APIs.

Broker verifies caller UID/signature and authorized device mode; validates dimensions, lengths, fence ownership, monotonic timestamps and epoch. Bound buffer counts/bytes and reject stale frames. Share buffers through supported native handles/shared memory, not giant Binder parcel payloads. Queue overflow drops stale video while retaining monotonic time; audio underrun uses prepared ambient/fallback PCM. A separate stop latch cannot be blocked by media traffic. Release buffers exactly once on process death/reconfiguration.

Persist protected-route state in the system service so Amara death cannot silently reconnect a live platform capture to physical sensors. Recover to safe synthetic output or a disconnected protected stream, never real camera/mic. Scope an arm transaction to the target capture lifecycle and verify protection is active **before opening the platform's LIVE camera preview**, not merely before tapping Go Live.

## Avatar, voice and script requirements retained

Keep60 s seller face/gesture capture,90 s voice enrollment,30 validated3–5 s loops,30 s ahead buffer,90 s evergreen fallback, grounded catalogue/deals, configured language/persona, interruptible comment responses, encrypted media and seller deletion. Physical recording during explicitly consented enrollment is separate from live: if “real camera never used” includes enrollment, samples must be imported instead.

Kokoro is the requested Sanaa voice engine. Its upstream packaged-voice API does not by itself establish seller cloning from the90 s sample. Add an explicit Kokoro-compatible voice-enrollment research/qualification ticket; pin any encoder/training weights, commercial rights and language support. Do not call a preset or mixed stock voice a clone. If it fails seller similarity/language tests, the Kokoro clone requirement remains blocked; selecting a different cloning engine is a separately recorded change, not silent compliance. Kokoro also does not generate lip-synced video: a separately licensed lip-sync runtime remains mandatory behind Sanaa's single media service interface.

GroqScriptEngine lives in Kotlin for this revision. It makes bounded text requests, validates schema/IDs/deals and treats comments as untrusted text. Sanaa repeats factual/authorization validation before media generation. Maintain session state locally; “single API call” does not mean a provider keeps a durable six-hour session. Never let model output directly tap UI or mint prices/promotions.

## Accessibility, replay and lifecycle

Retain existing planner reservations, final effect guards, durable state/epoch, retry/outbox and seller isolation. Replace the old screen-capture capability gate with the system-camera/audio gate. Certify TikTok and YouTube separately: each requires actual eligible account, supported build/locale, reachable UI, live video/audio, accessible comments, end confirmation and replay behavior. No API fallback for inaccessible comments.

While LIVE, platform remains foreground. Process actual exposed comment nodes with bounded queues/dedupe/gap metrics; fast/hidden/custom-rendered comments can be missed. “Real time” is a measured latency target and coverage report, not a claim that Accessibility sees hidden data.

Extend end workflow: WINDING_DOWN → END_PENDING → ENDED_VERIFIED → REPLAY_PENDING → REPLAY_VERIFIED → LOGGING. Reuse publication transactions and pre/post evidence. Determine whether each app offers a saved replay, automatic archive, an explicit publish action or none. Do not duplicate an automatic archive. If the replay is unavailable, mark `REPLAY_UNAVAILABLE`; uploading a local recording instead is not an implicit substitution. Six-hour local recording has major storage costs and needs a separate disk budget if explicitly selected. Crash between Publish and verification must reconcile, never blindly publish again.

No repeated Amara confirmation is intended for eligible, enrolled scheduled operations. Initial enrollment, legitimate permissions/account login and system-image provisioning remain required. Recurring platform consent/challenges, OS permission withdrawal, account restrictions and unknown effect states cannot be guaranteed away. Do not bypass security prompts or conceal Android privacy indicators.

## Supersession map for existing package

| Earlier item | Required revision |
|---|---|
| README/ARCHITECTURE/ADR001–002/LC-01/LC-15/LC-16 | System provider/audio route replaces screen sharing; no MediaProjection transport. |
| LC-17 / backend-only Groq | Kotlin direct Groq client with credential gate; backend validates supplied structured scripts. |
| LC-02/13 / selected alternative voice | Kokoro-compatible cloning qualification is primary; alternative engine requires explicit change. |
| LC-18 / safe comments during screen share | Actual normal platform LIVE tree coverage and measured response, no screen-share privacy assumption. |
| LC-25 / app-only memory | Budget app plus dedicated media broker/HAL incremental memory and whole-device pressure. |
| LC-26 / APK-only rollout | Versioned compatible system-image/APK pair; firmware-specific recovery and signing qualification. |
| Existing OpenAPI script generation | Keep as legacy until updated; direct Groq result needs Sanaa `validate script` contract before chunk request. |
| Missing replay | Add per-platform replay state/evidence and publication idempotency. |

The previous OpenAPI/ticket graph verification certifies the previous package only. Do not treat it as validation of this revised architecture. Before feature coding against the old contract, implement SM-01 below to reconcile its schemas/tickets. Existing catalogue/auth/enrollment/events/analytics contract shapes remain useful inputs, not a claim that all interfaces already match this revision.

## Ordered implementation tickets

All files below are proposed new paths unless existing. System source is a separate versioned AOSP/device checkout, not a vendor directory silently created in the application repository. No platform source or flashable image is currently established by this plan.

### SM-00 — Select and qualify a controllable device platform

- Files: `mission/live-commerce/system/device-manifest.json`, `system/QUALIFICATION.md`.
- Input: actual device inventory, OEM/build access, vendor BSP/kernel/licenses, recovery/signing/update capabilities.
- Output: pinned supported device/OS source manifest and deployment prerequisites, or explicit BLOCKED finding.
- Acceptance: camera/audio system integration is buildable with required vendor components; app compatibility and stable signed OTA route identified;3 GB hardware available. No promise to retrofit arbitrary OPPO/Tecno/Infinix devices.
- Tests: reproducible stock-equivalent build on authorized lab target; camera/audio/telephony regressions; recovery rehearsal after separate flashing authorization. Read-only discovery can begin immediately.

### SM-01 — Reconcile contracts and tickets before integration

- Depends: SM-00 discovery; source-neutral contract drafting can proceed while hardware access is unresolved.
- Files: `mission/live-commerce/{openapi.yaml,tickets.json,TICKETS.md,requirements.json,ADRS.md,ARCHITECTURE.md}`, `services/live-commerce/src/script/validate.ts`, `app/src/main/kotlin/co/sanaa/agent/live/script/GroqScriptEngine.kt`.
- Input: this revision and existing package; actual direct Groq credential options.
- Output: revised normative OpenAPI/ticket graph, script-validation DTOs, media timing/voice/MP3 fields and replay observation schemas; credential decision.
- Acceptance: only Groq/Sanaa destinations in Amara; Sanaa revalidates untrusted text/product/deal fields. No direct platform client. Old server-Groq and screen-sharing assumptions removed from active contracts. Real credential arrangement, no fleet secret in APK.
- Tests: schema positive/negative fixtures, text/price injection, expired credentials, asset-host allowlist, replay dedupe; static and runtime network destination checks.

### SM-02 — Implement protected system media broker

- Depends: SM-00.
- Files in platform checkout: `vendor/sanaa/media/Android.bp`, `aidl/ISanaaMediaBroker.aidl`, `MediaBroker.cpp`, `BufferPool.cpp`, service init/VINTF entries and narrowly scoped SELinux policy.
- Input: system build/interfaces and local IPC contract above.
- Output: authenticated session/epoch control and bounded shared buffers for audio/video consumers.
- Acceptance: physical-source fallback impossible for armed target capture; no permissive SELinux or universal privileged caller; crash-safe routing state.
- Tests: unauthorized caller, buffer bounds/fence fuzzing, duplicate epoch, producer death, broker restart, saturation and stop priority.

### SM-03 — Implement and qualify camera provider and selection

- Depends: SM-02.
- Files: platform `vendor/sanaa/media/camera/{CameraProvider.cpp,CameraDevice.cpp,CameraSession.cpp,Metadata.cpp}`, provider manifests; explicitly inventoried framework routing patches if necessary.
- Input: decoded test frames; unmodified platform app selection observations.
- Output: synthetic camera frames consumed by TikTok and YouTube independently.
- Acceptance: normal app capture opens the synthetic route at30 fps; no physical sensor opens while armed; Camera1/2 path actually used passes. Merely appearing in a camera enumeration utility is insufficient.
- Tests: all negotiated streams/formats, orientation/mirror, multiple output surfaces, flush/reopen, camera flip, consumer/producer death, frame/timestamp/fence validation, receiver-visible test pattern. Record unsupported app behavior honestly.

### SM-04 — Implement and qualify synthetic microphone route

- Depends: SM-02.
- Files: platform `vendor/sanaa/media/audio/{VirtualInput.cpp,AudioClock.cpp}`, audio policy configuration; explicitly inventoried AudioPolicy/AudioFlinger/framework integration patches if needed.
- Input: reference PCM/timecode; real recorder source/format observations.
- Output: synthetic input consumed by each unmodified platform app with no real-mic samples.
- Acceptance: actual routing verified, not just registered device; mic exclusion persists across route changes; emergency calling not broken.
- Tests: spoken/clap probe near phone, headset/Bluetooth, capture source changes, rate/channel negotiation, concurrent recorders, revoke/session death and restoration. Receiver recording confirms intended voice.

### SM-05 — Connect Kotlin media producers and synchronization

- Depends: SM-03/04; mock broker development may precede them.
- Files: `app/src/main/kotlin/co/sanaa/agent/live/media/{VirtualCameraService.kt,VirtualAudioService.kt,AvatarEngine.kt,MediaTimeline.kt}`, `app/src/main/cpp/live/{MediaBridge.cpp,BufferTransport.cpp}`, native build rules.
- Input: Sanaa video/MP3 manifests and system broker client.
- Output: hardware-decoded frames and aligned PCM on bounded shared timeline.
- Acceptance: no speaker relay, no rawframe batch heap, bounded native buffers,30 fps, seamless transitions;≤80 ms receiver A/V error over6 h. Broker/HAL memory counted with app.
- Tests: MP3 delay/padding, fragment replacement, dropped frames, thermal/memory pressure, buffer release, clock drift,90 s Sanaa outage. Separate full internet outage cannot preserve remote delivery.

### SM-06 — Qualify Kokoro seller enrollment and media API

- Depends: SM-01; independent of system hardware.
- Files: `services/live-commerce/src/inference/{KokoroVoiceAdapter.ts,VoiceEnrollmentAdapter.ts}`, `models/kokoro-manifest.json`, existing enrollment/chunk worker modules and OpenAPI fixtures.
- Input: consented90 s recording, pinned licensed cloning encoder/training artifacts if available, target language evaluations.
- Output: seller-specific voice artifact and synchronized MP3/video through Sanaa, or an explicit failed clone/language result.
- Acceptance: actual seller similarity and Luganda/Swahili/English/French results recorded; preset voice isn't a clone; separately licensed lip-sync renderer; full30–45 s result within8 s remains a measured target.
- Tests: two-seller isolation, consent deletion, language/similarity panel, codec alignment, cold/warm load and licensing inventory. Do not turn model research uncertainty into a guaranteed coding deliverable.

### SM-07 — Integrate UI lifecycle, comments and replay

- Depends: SM-01/05; prior planner/admission fixes required.
- Files: `live/platform/{TikTokLiveUiAdapter.kt,YouTubeLiveUiAdapter.kt}`, `live/comments/LiveCommentObserver.kt`, `live/session/LiveSessionManager.kt`, `live/replay/ReplayPublisher.kt`, redacted per-app UI fixtures under Android tests.
- Input: camera/audio certificates, account/build/locale capability and safe effect boundary.
- Output: prepare → arm → open platform → verified Go Live → comments/control → verified end → verified replay/archive.
- Acceptance: all consequential actions through SideEffectRunner; normal platform UI; no physical input leakage even in preview; no duplicate LIVE/replay; accessible comments measured rather than claimed complete. Both platforms have separate evidence.
- Tests: version drift, account challenge, blocked comment/link, slow feed, owner off, camera flip, stream-ended-but-replay-pending, automatic archive, missing replay, crash after publish.

### SM-08 — Certify performance, firmware safety and unattended behavior

- Depends: SM-06/07 plus existing privacy/logging/identity tests.
- Files: `mission/live-commerce/system/evidence/`, `system/RECOVERY.md`, `system/COMPATIBILITY.md`.
- Input: actual3 GB device, signed system/APK pair, authorized platform tests.
- Output: six-hour capture/receiver traces and compatibility certificate.
- Acceptance: total incremental Amara APK+broker+provider memory<400 MiB, no sensor leakage,≤80 ms A/V drift, measured30 fps, original comment/generation targets, repeated scheduled starts after enrollment. Document any recurring owner prompt as an unmet zero-intervention requirement.
- Tests: in-process crashes, provider/audio daemon death, system restart, power loss, network partitions, device/app updates, thermal throttling and OTA rollback. OS/platform interruption remains possible; do not call failure recovery universal uninterrupted survival.

### SM-09 — Pilot provisioned nodes and close original requirements

- Depends: SM-08 and existing rollout/security gates.
- Files: `mission/live-commerce/system/PILOT.md`, per-node certificates, revised existing rollout/requirements records.
- Input: reviewable image/APK artifacts, recovery path and concrete deployment authorization.
- Output:1→3→10 node rollout with pinned compatible images, measured data/compute costs and rollback.
- Acceptance: original catalogue/cadence/privacy/logging/analytics work retained; firmware provisioning completed by Sanaa/installer rather than assumed seller skill. Registered100k nodes is distinct from100k concurrent generated streams.
- Tests: full regressions, safe stop before rollback, key preservation, post cadence/replay, software-update incompatibility and fleet kill switch.

## Definition of completion

The full requested behavior is complete only when system input selection/routing, Kokoro cloning/languages, both platform UI paths, replay, unattended starts and original performance targets have passed actual tests. This plan supplies a technically plausible system-engineering route, not a guarantee that a particular retail phone or platform app will accept it. If device-system control cannot be obtained, there is no honest APK-only implementation of the exact diagram.

## Primary sources

- [AOSP camera HAL architecture](https://source.android.com/docs/core/camera/camera3_requests_hal): providers implement camera discovery and capture below the app interface. System selection/routing proposed above is engineering work, not a claim of an existing TikTok integration.
- [AOSP HIDL audio integration](https://source.android.com/docs/core/audio/hidl-implement): audio HAL and policy are system/vendor integration concerns for these Android generations.
- [Kokoro upstream](https://github.com/hexgrad/kokoro): documented packaged voice use does not establish the requested arbitrary seller enrollment capability. Any additional cloning implementation requires its own evidence.
