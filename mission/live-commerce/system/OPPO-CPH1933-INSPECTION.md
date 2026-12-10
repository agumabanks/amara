# OPPO CPH1933 read-only inspection — 2026-09-28

Target: connected OPPO CPH1933 / OP4B79L1, distinct from the simultaneously connected TPS450M. Read-only adb shell queries only; no su invocation, reboot, root attempt, permission change, installation or flash.

| Field | Observed |
|---|---|
| Android / ColorOS property |11 / API30 / V11.1|
| Build |CPH1933_11_F.11, user|
| Security patch |2021-11-05|
| Board |trinket|
| Total reported RAM |3,711,060 KiB, approximately3.54 GiB usable physical total|
| Available RAM at sample |592,076 KiB; instantaneous, not a performance baseline|
| Verified boot property |orange|
| Flash locked property |0|
| OEM unlock supported / allowed properties |1 / 0|
| ADB shell identity |uid2000, ordinary shell, not root|
| su lookup |not found in shell PATH; not an exhaustive rooting assessment|
| SELinux |Enforcing|
| Treble property |true|
| Amara |0.10.77 /90; installed under /data/app; package flags do not show SYSTEM or PRIVILEGED|
| Accessibility |Sanaa Agent enabled and bound; crashed set empty|
| Overlay permission |allow|

Interpretation: orange plus flash.locked=0 are consistent with an unlocked boot state, but properties alone are not a verified bootloader/root certificate. The OEM-unlock-allowed property is separately0; do not treat the properties as authorization to flash or proof of a supported procedure. Root access was not demonstrated. Amara is currently a regular installed app, not a system/privileged app.

The device is suitable for further read-only provisioning feasibility work. It is not yet qualified for synthetic camera/audio integration. Matching firmware/recovery resources, vendor interfaces, maintainable system-component installation and actual platform A/V consumption remain unverified. Existing Accessibility binding is healthy and should be preserved.

See [root-capable device strategy](ROOTED-DEVICE-STRATEGY.md). No device input/output test or media soak was performed.
