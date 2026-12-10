# Review of the proposed parallel executor brief

2026-09-28. Reviewed the owner-supplied attachment. Preserve SYSTEM-MEDIA-PLAN as architectural authority. No feature code, permission, app installation, firmware or public broadcast changed during this review.

## Blocking error in T1-01

An application overlay changes what is composited onto the local display. It does not replace the camera buffers delivered to TikTok's encoder. Covering the preview with an avatar therefore does not establish that the viewer sees the avatar: the physical camera can continue broadcasting beneath the local covering.

T1-01's acceptance test, “avatar visible on TikTok Live preview,” is insufficient and could certify a privacy failure. The required acceptance is **avatar present in the received broadcast and physical scene absent**. A local overlay can be useful for private controls or preview, but is not an APK-only virtual camera transport. Actual platform screen sharing is a different capture mode, previously discussed; it must not be implied by an ordinary camera LIVE preview.

This follows from the distinct Android interfaces: [overlay windows](https://developer.android.com/reference/android/view/WindowManager.LayoutParams) control display layering, while [camera capture sessions](https://developer.android.com/reference/android/hardware/camera2/CameraCaptureSession) deliver camera frames to configured output surfaces. No device broadcast was performed here; this is an architecture finding, not an invented failed receiver test.

## Other required corrections

1. Speaker/earpiece relay may produce sound in a physical mic but cannot be certified “every phone,” ambient-free or consistently synchronized. It captures shop speech/noise and is vulnerable to audio processing, route changes and physical volume. The new brief permits this explicitly as an experiment, but it does not solve the missing video transport. Do not ship it as successful avatar LIVE.
2. Android Keystore generally holds the encryption key used to encrypt the Groq credential; do not describe arbitrary API-token text as a native Keystore key entry. Use owner-scoped credentials, quotas, expiry/revocation and encrypted private storage. The attachment explicitly permits Sanaa proxy fallback: record that selected topology when used, without inventing temporary Groq tokens.
3. Accessibility view IDs identify views, not necessarily unique messages. Recycled list nodes can carry many different comments. Dedupe with session, author pseudonym, normalized text, available timestamp and a bounded observation window; measure possible collisions/misses.
4. An app cannot always restart/re-enable a disabled Accessibility service by itself. Distinguish in-process restart from OS/permission/OEM recovery. The owner's visible settings may be required. No protected setting writes or consent bypass.
5. “Mute other apps and notifications” is not an unconditional APK capability. Notification-policy access and audio focus/routing must be explicit and tested; restore user state. Avoid promising total silence on arbitrary phones.
6. Resolve the brief's conflicting battery rules: proposed default is admission >40%, warning at30%, controlled wind-down at20%. Rescheduling applies before start; an active session cannot be retrospectively rescheduled. Charging/thermal safety remains separately measured.
7. A30 s queued programme must remain interruptible to meet10 s comment response. Do not require every newly arrived response to sit behind30 s of buffered speech. Maintain independently replaceable future chunks and fallback.
8. Zero dropped frames, any component restart within3 s, universal six-hour survival, enrollment<10 min and arbitrary-phone compatibility are targets requiring evidence, not promises established by a prompt. Provider/OS/platform failure can end capture.
9. “Deletion removes all traces” must specify online objects, worker temp files, local caches, keys, backups and in-flight downloads. Define a testable24 h online deletion/key-revocation SLA and explicit backup treatment; do not claim remote cached copies are erasable by assertion. Use random seller-specific encryption keys wrapped by KMS, not a key derived only from a public account ID.
10. Preserve behavior, not literally every source line: integrating a work type, admission guard and lifecycle repair requires small reviewed changes to existing code. Regression tests and narrowly scoped patches enforce preservation.
11. Retain one canonical API contract. Map proposed `/v1/live/*` routes into the existing specification in SM-01; do not maintain incompatible duplicate enrollment/chunk APIs. Enforce tenant identity independently of supplied `shopId`, bounded pagination/uploads, idempotency and validated-script references.
12. The attachment mislabels SM-02 as a camera provider. In the controlling plan, SM-02 is the privileged media broker, SM-03 camera integration, SM-04 audio integration. Keep those dependencies intact.

## SM-00 read-only discovery actually performed

`adb devices -l` reports one connected TPS450M/bengal at192.168.1.66:5555. Targeted property reads report Android11/API30, build type `user`, verified boot state `orange`, flash locked property `0`.

Those boot properties suggest an unlocked/unverified boot configuration; they do NOT prove availability of a complete BSP, camera/audio vendor source, working image build, recovery method, signing keys or platform compatibility. No unlocking or flashing was performed. AOSP checkout probes at the application `.repo`, `/opt/aosp`, `/root/aosp` and `/var/www/aosp` found none; this was a limited path check, not a whole-machine proof of absence.

SM-00 remains **BLOCKED for system implementation qualification** until a versioned device/BSP/vendor-interface source manifest, reproducible build environment and authorized recovery/signing strategy are supplied or located. Read-only investigation may continue. An already unlocked device is not evidence that the HAL project is ready to build.

## Corrected parallel execution instruction

Use the following amendment before the attached executor brief:

> Treat SYSTEM-MEDIA-PLAN as controlling. Do not implement or certify T1-01 overlay compositing as a broadcast media source: a local overlay is not present in ordinary camera encoder output. T1-01 is BLOCKED as a production transport. Do not begin a public camera LIVE under an overlay to test this; real camera content could be transmitted.
>
> Track1 now develops the shared Kotlin/TypeScript components: validated scripts, Sanaa media client, bounded player and timeline, catalogue, enrollment, comment selectors/fixtures, scheduler reservations, session state, telemetry and replay reconciliation. Exercise media in a private local test harness; exercise platform navigation only within authorized device tests. Shipping these components is not shipping a functioning avatar LIVE transport. T1-04 physical audio relay is an optional explicitly labeled experiment, not a release substitute for system audio.
>
> Track2 performs SM-00 read-only platform discovery and then SM-01–09 in order, preserving the broker/camera/audio dependency graph. No device mutation without separately authorized deployment. Verify actual remote-viewer camera/audio behavior on each platform only in an authorized test. Neither a camera enumeration app nor a covered preview is completion evidence.
>
> Continue all independent authorized work while recording hardware/model/access gates honestly. Use the corrections above for credentials, dedupe, permissions, battery policy, API contracts and deletion. Do not claim “any phone,” “ship avatar LIVE now,” or “zero manual intervention” until supported device/account evidence exists.

This preserves the benefit of parallel development without spending implementation effort on a media route that cannot achieve the stated result.
