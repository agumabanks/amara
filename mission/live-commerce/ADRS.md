> **Latest requirement revision (2026-09-28):** Read [SYSTEM-MEDIA-PLAN.md](SYSTEM-MEDIA-PLAN.md) first. It supersedes the earlier screen-sharing transport, backend-only Groq choice and voice-engine selection. The requested virtual inputs require a supported system-image/OEM integration; an ordinary APK is insufficient. Execute SM-00 discovery and SM-01 contract reconciliation before integrating against the older contracts below. No firmware installation is authorized by this planning document.

# Architecture decision records

All decisions are proposed implementation decisions under the user's latest constraints. Empirical dependencies remain gates.

| ADR | Decision and rationale | Rejected alternatives / consequence | Validation |
|---|---|---|---|
| 001 Platform interaction | Existing Accessibility boundary exclusively controls installed TikTok/YouTube UI. | Platform APIs, ingest keys, broadcaster and unofficial sockets violate scope. Built-in screencast feasibility must be proven. | LC-01/16; network-boundary tests. |
| 002 Avatar input | Candidate platform-owned screen capture of Amara's native player with internal audio. | Camera2/AudioTrack do not register virtual inputs. Physical camera/speaker relay changes quality/privacy and is not an implicit fallback. | LC-01 end-to-end viewer test. |
| 003 Session authority | Durable on-device manager; backend stores observations. | A server cannot assert effects of UI taps. Unknown is a first-class recovery condition. | LC-05/20 replay and crash tests. |
| 004 Scheduling isolation | Short first-class LIVE_SESSION work plus persistent screen reservations. | Holding global mutex for hours starves the agent; generic priority alone cannot prevent races. | LC-06/07 concurrency tests. |
| 005 Lifecycle ownership | Structured coroutines, bounded flows and explicit supervisors; mediaPlayback FGS for actual player. | SupervisorJob is not automatic restart; existing dataSync FGS is not blanket permission for continuous media. OS termination cannot have a hard3 s guarantee. | LC-20/24/25. |
| 006 A/V clock | Muxed H.264/AAC, hardware decode, single media clock, boundary-safe fragment substitution. | Independent MP3/video players accumulate drift; raw frame loops waste memory. NDK deferred until measured need. | LC-15/25 drift/transition tests. |
| 007 Fast responses | Interruptible future programme with independent evergreen fallback. | FIFO30 s buffer violates8–10 s response target. Actual capture→viewer latency still gates release. | LC-17/18/25. |
| 008 Voice/avatar runtime | Evaluate Chatterbox and MuseTalk under pinned model/dependency licenses. | Kokoro is not assumed seller cloning; research Wav2Lip licensing is unsuitable by default. Luganda and visual quality remain unverified. | LC-02/13/14. |
| 009 New backend boundary | TypeScript sidecar with own migrations/adapters; upstream inference processes isolated. | Rewriting Laravel or new Python application logic violates scope/cost. Narrow legacy PHP repair remains explicit maintenance gate. | LC-00/04/08/23. |
| 010 Seller authority | Short-lived signed grants bound to current shop/device; KMS envelope encryption with seller context. | Password-derived raw encryption keys and client-supplied shop IDs are unsafe. Rekey/deletion add operational work. | LC-08/12/21. |
| 011 Truthful commerce | Immutable ID-based catalogue with bounded freshness and server-validated deals. | Name-keyed legacy cache and model-created prices risk false claims. Offline resilience has truthful-content limits. | LC-09/11/17. |
| 012 Comments and metrics | Sample accessible visible UI; track gaps and verify writes; null unavailable measurements. | Accessibility cannot guarantee hidden comments. Engagement does not establish orders or GMV. | LC-18/19/22. |
| 013 Recovery safety | Fence effects/jobs by epoch; reconcile unknown UI before retry; stop latch outranks all queues. | Blindly repeating Start/Post can duplicate effects; expiring a reservation doesn't prove stream ended. | LC-03/05/20. |
| 014 Capability rollout | Build/account/device/locale allowlist with expiring evidence and disabled-by-default mode. | A universal promise across Android9–12 is unsupported, particularly internal sound and OEM survival. | LC-24/26. |
| 015 Observability | Bounded metadata outbox + separate consent-controlled comment processing; no raw media logging. | Synchronous JSONL in render/event hot paths causes latency and privacy risks. | LC-19/21. |
| 016 Fleet scale | Tenant/region partitioning, admitted GPU jobs, immutable CDN fragments and durable dedupe. | 100k registered is not evidence for 100k concurrent. Cost/throughput budgets are release gates. | LC-25/26. |
| 017 Native UI | Kotlin onboarding/settings Activity with native entry routes. | New Flutter feature logic would violate requested language standard; optional small navigation exception is isolated. | LC-10/10B. |
| 018 Failure honesty | Separate Sanaa outage/local fallback from platform uplink failure; surface unmet promises. | Buffers cannot deliver internet media through a disconnected phone. No automatic scope downgrade. | LC-20/25. |
