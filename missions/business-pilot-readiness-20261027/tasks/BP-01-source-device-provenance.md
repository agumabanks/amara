# Task specification — BP-01 Source and device provenance

Task ID/title: BP-01 — Source and device provenance
Accountable owner: UNASSIGNED (engineering execution recorded by agent on 2026-10-27)
Source baseline: Sanaa-Agent `60636b4b1a9399db008316277cc5da2993dd7e00` (stale checkout) and canonical `/var/www/cards.sanaa.ug/amara-canonical` `d04b7446cae94f5ee1fe4bf4a74eb1534a8db261` (actual device source)
Status: IN_PROGRESS → TESTED for inventory; upgrade/rollback rehearsal BLOCKED on installation authority
Reviewer: Owner / independent reviewer required before ACCEPTED

## Behavior and scope

User/business scenario and problem:
Before packaging, installing, or promising a pilot, the team must know exactly which source produced each installed APK. The recorded mission note named checkout code 250 but the phones run 311 (OPPO) and 298 (TPS). Installing code 250 would be a downgrade and could disrupt live queues, receipts and uncertain effects.

Exact supported scope:
Read-only inventory of the two connected physical phones (`CPH1933` / OPPO, `TPS450M`), the four local checkouts, installed package metadata, APK hashes/signers/versions, pulled database schema versions from the debuggable TPS device, and a reproducible source-identity manifest. No installation, no data clearing, no message sending.

Unsupported scope and owner-visible explanation:
- Production signing, Play distribution and a release-candidate APK are out of scope.
- The currently installed OPPO build is not debuggable; its private databases and exact dirty-build content cannot be read.
- An upgrade/rollback rehearsal requires installing a forward build. Root `AGENTS.md` and mission AGENTS.md require explicit owner authorization for installations. This remains BLOCKED.
- The mission checkout (`Sanaa-Agent`) is not the source of either installed build. It must not be used as the base for a pilot build without a separate reconciliation decision.

Concrete positive examples and expected outputs:
1. Running the provenance collector produces JSON containing: commit, branch, dirty-file count, dirty patch digest, tracked-tree digest, versionCode/versionName, APK SHA-256, signer certificate SHA-256, ABI and device identity.
2. OPPO versionCode 311 resolves to canonical commit `00f127a` where `app/build.gradle` first declares 311; HEAD `d04b744` later adds settings UI without changing the version.
3. TPS versionCode 298 resolves to canonical commits from `31f6f25` up to before `4b7ddb8` (which bumped to 299).
4. The inventory shows both phones share the same debug signer certificate SHA-256 `83a176...0729`, so a forward build signed with the same key can upgrade in place.

Concrete refusal/failure examples and expected behavior:
- If a proposed build has versionCode ≤ installed version, the collector/plan must mark it INVALID_FOR_UPGRADE, not install it.
- If the source checkout HEAD is `60636b4` (code 250), the manifest must say `stale_checkout` and refuse to describe it as device source.
- If a device is offline or not debuggable, the manifest records `UNKNOWN`/`INACCESSIBLE`, never an inferred database version.

Dependencies and assumptions requiring evidence:
- The exact installed OPPO artifact is identified by versionCode 311, versionName 0.10.293 and hash; whether the two uncommitted settings files were included in that build is UNKNOWN because the build timestamp precedes the settings commit.
- TPS databases were read read-only from the debuggable package. No customer content is copied into Git.
- Installation authority is not implied by this task.

## Contract and design

Inputs, authoritative facts and validity:
- `git rev-parse HEAD`, `git status --porcelain`, `git diff HEAD --binary`, `git ls-tree -r HEAD`.
- `aapt dump badging`, `apksigner verify --print-certs`, `sha256sum`.
- `adb shell dumpsys package co.sanaa.agent`, `getprop`, `settings get secure enabled_accessibility_services`.
- TPS-only pulled SQLite `PRAGMA user_version` and table names.

Business/account/recipient identity and allowed destinations:
Not applicable to source inventory. Device serials and package names are recorded; no customer identity is collected.

Permissions, consent, exact approval and grace behavior:
Read-only ADB inspection only on owner-connected engineering devices. No approval, consent or grace state is changed. Existing SideEffectRunner and uncertain receipts are untouched.

State machine/checkpoints, side effects and completion proof:
COLLECT → DIGEST → RECONCILE → REVIEW. Completion proof is the generated manifest plus this specification and test output. No device side effect.

Cancellation/opt-out/owner takeover/pause:
The collector is idempotent and read-only; no pause state is altered.

Idempotency, uncertain outcomes and recovery boundaries:
Hashes are deterministic for a fixed source snapshot. Untracked files are included by path and content hash. Device values are timestamped observations, not live guarantees.

Data schema, migration, retention, export and deletion:
JSON manifest only; no raw APK, database content, phone number, chat or credential is stored in Git. APKs remain in `/tmp/opencode/bp01-apks`. Retention follows DATA_AND_EVIDENCE.md; the manifest contains only hashes and versions.

Components/files and existing consumers affected:
New mission tooling and evidence only. No application source is modified by BP-01.

UI language, accessibility and performance budgets:
None. Collector runs off-device.

Threat/abuse cases and hard enforcement outside prompts:
- Manifest must not contain secrets or customer data.
- Hash mismatch or version regression must fail closed in any later release check.
- A dirty patch digest is mandatory; HEAD alone is insufficient.

## Learning and measurements

Eligible opportunity and matured outcome definition:
Not a pilot capability. Evidence completeness is the measure.

Events/IDs, quality labels and evidence lineage:
`source-manifest.json` and `device-inventory.json` under `evidence/bp01/`. Each references the collector version and observation time.

Relevant lesson/fact versions; adaptation authority; holdout strategy:
No learning candidate.

Metrics and predeclared thresholds; unavailable evidence:
Manifest must include every field in acceptance or explicitly mark UNKNOWN. Installation/rollback rehearsal is UNCERTAIN until authorized.

## Acceptance and release

Behavioral unit/integration cases with exact expected results:
1. Collector on `Sanaa-Agent` reports HEAD `60636b4...`, versionCode 250, dirty-file count and patch digest.
2. Collector on canonical reports HEAD/branch/version and dirty digest.
3. Collector on APKs reports 311/0.10.293 and 298/0.10.280 with hashes and identical signer.
4. Device inventory reports model, Android 11/SDK 30, version codes, Accessibility service enabled, database user_versions.
5. Negative: code 250 build is flagged as not upgradeable over 311/298.

Negative/regression cases and existing routes protected:
No application code/test is changed. Existing receipts, databases and queues are not modified.

Controlled device cases and independent outcome evidence:
Read-only ADB observations on both phones at 2026-10-27. No APK installed. Device-verified source identity is limited to package metadata and pulled APK hashes; database versions only for TPS.

Pilot cohort, sample/window, quality reviewer and owner acceptance:
No pilot. Owner must review and explicitly authorize any installation or upgrade rehearsal.

Source manifest, build/signer/APK/device identities:
See `evidence/bp01/source-manifest.json` and `evidence/bp01/device-inventory.json`.

Rollback/canary plan and preservation of receipts/settings/holds:
Forward-only plan: build from canonical HEAD with a new versionCode > 311, same signer, no data clear. Rollback to the currently installed 311/298 APKs only if a forward build fails and only after reconciling in-flight uncertain effects; never force a downgrade or clear data. Exact rollback APKs are retained by hash in `/tmp/opencode/bp01-apks` for engineering, not Git.

Remaining blockers, responsible person and next action:
- BLOCKED: installation and upgrade/rollback rehearsal need explicit owner authorization and a quiet window with no unsafe in-flight action.
- BLOCKED: exact dirty-build composition for OPPO 311 is UNKNOWN.
- Next: owner confirms canonical HEAD `d04b744` as the integrated base and authorizes a forward build/install window; then repeat the manifest for the newly built artifact.
