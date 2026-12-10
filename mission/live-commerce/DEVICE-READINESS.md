# Device and platform readiness certificate

Use the [Amara device recovery skill](/root/.codex/skills/amara-apk-device-recovery/SKILL.md) for actual installation/recovery. This package performs neither. Preserve app data; no uninstall, no OPPO force-stop, no protected Accessibility-setting or overlay AppOps writes. Stop phone-control testing while Accessibility is unbound/crashed; owner-visible settings are the recovery path.

## Current evidence

Only `192.168.1.66:5555`, TPS450M/bengal, Android11, arm64,4 GB-class, was observed. Amara0.10.77/90 was foreground-service active and battery-whitelisted, but Accessibility enabled/bound sets were empty. It is not evidence about an OPPO phone,3 GB survival or a TikTok LIVE-capable account. See Phase1 device snapshot for timestamp and commands. Refresh read-only facts before work; do not equate version number with source APK hash.

## LC-01 feasibility procedure — before transport coding

1. Record device/build/OS/RAM, installed TikTok package/version/locale, account identifier hash/market and owner authorization. Inspect actual normal UI through enabled Accessibility. Do not start a public stream for discovery.
2. Locate LIVE and any native screen-sharing mode; record actual visible title, audio and privacy controls. No API, stream key, developer menu, root, third-party broadcaster or relabeling as gaming. No mode means avatar route FAIL for this profile.
3. In a private/test mode where genuinely available and authorized, play a test avatar clip in Amara; observe remotely that screen video AND internal sound are captured while physical mic remains excluded. Speak/clap near the device to test mic isolation. A local preview alone is insufficient.
4. Prove comment observation while avatar continues, exact supported comment/link action, safe start/end navigation, and no capture of other apps/notifications/keyboard/private owner data. Full-display capture with unsafe UI switches fails. Record coverage, omissions and privacy boundaries.
5. Test lock/unlock, app switch, incoming call, audio focus loss, Bluetooth/headset changes, thermal event and capture grant withdrawal. Test two scheduled starts separated by a full stop to establish whether owner consent is required every time. Do not assume that a successful one-time manual start proves zero-touch scheduling.
6. Record start/live/end UI evidence and no duplicate effects. Bind certificate to app/build/locale/account/device/settings; expire after30 days or any relevant update/revoked permission. This is not blanket account permission for future public tests.

If private TikTok testing isn't available, finish non-broadcast UI discovery and local media fixtures; present a concrete public test for owner authorization before transmitting. Do not use YouTube success as TikTok certification. Its documented mobile screencast is a separate capability only.

## Owner-visible battery setup and OEM evidence

At first enrollment (not silently at install), explain6 h foreground playback/data use; use standard battery settings intent and notification/accessibility settings pages. Request any exemption only through supported owner-visible UI and confirm observed state. Preserve installed data and signed shop bindings. New recording permissions are requested when recording begins, not as a hidden startup side effect. Foreground-service type `mediaPlayback` must describe actual media playback; camera/mic acquisition only during explicit onboarding, released before LIVE.

| Manufacturer | Initial route to verify, not a universal certified menu | Additional certificate needed |
|---|---|---|
| Samsung One UI | Settings → Battery / Device care → Battery → Background usage limits → Never sleeping apps; app battery unrestricted setting if exposed | exact One UI/build labels, screenshots, unplugged6 h screen/playback run |
| OPPO ColorOS | App info → Battery usage/background activity; Phone Manager/App management startup controls where present | exact ColorOS labels, autolaunch and background state, accessibility Bound/not Crashed after restart |
| Tecno HiOS | Standard app battery/optimization settings plus manufacturer power/autostart manager if present | exact model/HiOS screenshots and observed state; no verified exact route yet |
| Infinix XOS | Standard app battery/optimization settings plus manufacturer power/autostart manager if present | exact model/XOS screenshots and observed state; no verified exact route yet |

The requested exact per-manufacturer flow cannot honestly be certified from one TPS device. LC-24 must capture reproducible numbered paths for the actual selected builds, including missing-menu fallbacks, before those models enter the allowlist. Marketing names alone are not a compatibility key.

Certificate JSON fields: certificateId, testedAt, expiresAt, evidenceHashes, deviceModel, buildFingerprint, apiLevel, ramBytes, apkHash, platformPackage/version/locale, accountHash/market, accessibilityEnabled/bound/crashed, batteryExemption, backgroundStartResult, screenCaptureMode, internalAudioResult, physicalMicExcluded, safeCommentAccess, safeLinkAction, zeroTouchRestarts, policyEvidence, privacyResult, soakReport, limitations, ownerTestAuthorizationReference. Missing critical fields mean NOT_READY. Redact account/screen data; keep evidence access restricted.
