> **Latest requirement revision (2026-09-28):** Read [SYSTEM-MEDIA-PLAN.md](SYSTEM-MEDIA-PLAN.md) first. It supersedes the earlier screen-sharing transport, backend-only Groq choice and voice-engine selection. The requested virtual inputs require a supported system-image/OEM integration; an ordinary APK is insufficient. Execute SM-00 discovery and SM-01 contract reconciliation before integrating against the older contracts below. No firmware installation is authorized by this planning document.

# Amara Live Commerce — executable mission package

Baseline Android revision: `60636b4b1a9399db008316277cc5da2993dd7e00`. Updated 2026-09-28 following the owner's **Accessibility-only platform interaction** instruction. The [Phase 1 source audit](../../docs/audits/live-commerce-2026-09-27/PHASE-1-AUDIT.md) precedes this plan; its statement that Phase 2 had not started is historical.

## Binding scope

TikTok and YouTube are operated through their installed phone UI, using the existing Accessibility side-effect boundary. No platform API client, OAuth integration, stream key, RTMP publisher, cloud broadcaster, private protocol or rooted camera/audio hook belongs in this implementation. Sanaa catalogue, media, logging and Groq requests remain permitted. TikTok is the required target; YouTube is not a substitute for an unmet TikTok requirement.

The candidate avatar route is **the platform app's own screen-sharing LIVE mode capturing Amara playback and its internal audio**. Whether that route exists and supports comments, physical-microphone exclusion, privacy and unattended scheduled starts on the actual account/device is UNVERIFIED. Accessibility cannot register a virtual camera or inject a microphone. LC-01 must prove this route before production avatar LIVE is enabled. If it fails, finish independent private components and report the exact missing capability; do not manufacture a working transport or silently switch to human-camera LIVE.

## Package

1. [Audit and source inventory](../../docs/audits/live-commerce-2026-09-27/PHASE-1-AUDIT.md).
2. [Blockers, disposition and risk register](BLOCKERS.md).
3. [Architecture and dependency map](ARCHITECTURE.md), [ADRs](ADRS.md).
4. [Execution tickets](TICKETS.md), machine-readable [tickets.json](tickets.json), [requirement coverage](requirements.json).
5. [OpenAPI](openapi.yaml) and [API semantics](API-NOTES.md).
6. [Performance and capacity](PERFORMANCE.md), [device readiness](DEVICE-READINESS.md), [rollout](ROLLOUT.md).
7. [Agent handoff prompt](AGENT-PROMPT.md), [sources](SOURCES.md), [package verification](verification.json).

All tickets are pending. This package resolves design ambiguities, specifies repairs and defines release gates; it does **not** claim software fixes, device recovery, cloning, platform access or performance measurements have already happened. Start LC-00 and LC-01; independent coding may proceed while device/model gates remain unresolved. No unsupported production mode may be enabled.

## Language and implementation boundaries

New Android feature logic and UI: Kotlin. New backend/API/worker orchestration: TypeScript in `services/live-commerce/` in this repository. Pinned upstream inference executables are dependencies, not new Python application code. SQL/configuration are infrastructure. No new C++ is justified until a measured bottleneck requires it. Existing Flutter navigation can remain untouched: native LiveActivity is accessible from an app shortcut and a notification action. Optional Dart navigation is separately identified.

The actual backend host is Laravel/PHP, not TypeScript. The new service uses its own versioned schema and authenticated adapters. Existing PHP race fixes are explicitly identified maintenance, pending agreement to that legacy-language exception; they are not claimed fixed by isolating Live. Never edit or migrate the running Laravel host as a substitute for a versioned, tested change.

## Definition of done

Coding completion requires real implementations and passing private integration/regression tests. Pilot readiness additionally requires device/account capability, privacy, media, language, licensing and soak certificates. Full mission completion requires every original promise to pass or a specifically recorded owner-approved scope change. A disabled feature is containment, not fulfillment.
