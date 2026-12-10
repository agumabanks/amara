# Provisioned/root-capable device strategy

Root-capable devices are a possible deployment vehicle for SYSTEM-MEDIA-PLAN, not a replacement for its camera/audio implementation. Root access, bootloader unlock, privileged application installation, platform signing and working media providers are distinct capabilities.

A supported root/module integration may permit a prototype without replacing the entire Android image. It still needs device/build-specific native camera/audio routing, service registration, scoped SELinux permissions, safe buffering, update compatibility and recovery. Do not claim every implementation necessarily requires a full custom ROM; equally, do not claim a generic root module automatically supports all phones or both platform apps. Arbitrary hooks in third-party app processes are not the selected production architecture.

Preferred fleet admission: a small documented model/build allowlist, reproducible provisioning, compatible signed app/system-component pair, rollback and sensor-isolation tests. Root on every device is neither a sufficient compatibility test nor necessarily a permanent production requirement: an OEM-provisioned image can supply the integration without granting routine root access to the seller or Amara UI process.

Execution order:

1. Read-only identify model/build, current boot properties, installed app privileges and accessible vendor interfaces. Presence of `su` is a clue, not proof of authorized working root; absence from PATH does not prove root is impossible.
2. Verify a supported device-specific unlock/root/provisioning route and exact matching firmware/recovery resources. Do not infer unlock availability from an OEM-unlock setting or another phone's boot state.
3. Prepare a concrete recoverable lab deployment; separately authorize any unlock/flash/data reset. Preserve the working trader device until backup/recovery and account continuity are addressed.
4. Prove generated test frames and synthetic PCM reach unmodified TikTok AND YouTube on that build, with physical input excluded before preview. Enumeration/local overlay is insufficient evidence.
5. Integrate app scheduling, comments, scripts, media and replay; qualify six-hour performance, updates and rollback. Failure cannot silently reconnect physical sensors.
6. Scale only certified configurations. Budget OS maintenance per model/build, not merely per APK version.

Being in `/system/app` does not automatically grant privileged/signature permissions or register a HAL. Privileged placement and explicit permission allowlists are separate platform integration steps. Avoid disabling SELinux globally as an implementation shortcut.

Sources: [privileged permission allowlists](https://source.android.com/docs/core/permissions/perms-allowlist), [camera HAL](https://source.android.com/docs/core/camera/camera3_requests_hal), [bootloader state and unlocking](https://source.android.com/docs/core/architecture/bootloader/locking_unlocking).
