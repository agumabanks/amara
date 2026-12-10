# Connected-device follow-up — 28 September 2026

Both phones were connected and running 0.10.77 (90). OPPO Accessibility was bound and not crashed. TPS continued to fail before publication with the retained-media capacity error; latest fresh export confirms this is still active on the old build.

## OPPO evidence

The journal ending 13:30 UTC contains 145 WA_BROADCAST outcomes: 98 uncertain prior-dispatch holds, 36 search-surface failures, six exact-result failures, and five other outcomes (foreground, permission, catalogue, recipient uniqueness and one empty failure reason). These are repeated attempts, not distinct groups or a failure-rate denominator. Private UI inspection confirmed the current home exposes `search_bar_inner_layout` and the opened global search exposes `search_input`.

## Additional changes

- Search navigation waits for the real editable search surface and retries controls that have not mounted; it stops on foreground loss and does not repeat a successful click.
- The debug-only read-repair hook no longer resumes groups based on reason strings or old matching captions. It records a read-only inspection.
- Previously reviewed group scheduling and receipt safeguards remain included, together with the reusable creative-cache eviction fix for TPS.
- Version raised to 0.10.78 (91).

## Validation and packaging

72 focused tests across 21 suites passed, with no failures, errors or skips. The side-effect boundary check passed across 248 Kotlin files. The full Flutter-integrated release build is being attempted in `/tmp/amara-device-fix-20260928`, excluding only unfinished Avatar Ads Kotlin sources and KeystoreVault from that isolated copy. Shared Avatar Ads files are untouched. The earlier native-only validation harness is not a deployable app.

Installed OPPO certificate SHA-256: `83a1760330649b8de634583dde0a3ec853751fcdddea41fbf2cf026315960729`. Both installed packages report the same signing identity. The continuity-signing key matches the OPPO certificate.

## Still requiring evidence

A source fix and passing tests do not prove posting recovered. Installation, settled Accessibility readiness, fresh diagnostics, and an observed ordinary scheduled outcome are separate gates. Historical uncertain group sends must not be bulk-cleared, treated as delivered from an older same-caption message, or retried by diagnostic helpers. Existing lint failures remain an outstanding client-release gate.

The full device build uses the original Flutter project dependency and release configuration with `-PdeviceContinuitySigning`; no lint checks are disabled. Focused validation and source-boundary logs are retained alongside this report.

Full Flutter-integrated `assembleRelease` passed in 9m 51s, including lintVitalRelease. This does not supersede the broader earlier lint findings. APK SHA-256: `92c45d6d40ff4497b87aaeb457f678643d3f01df52adb33114fbf617d305b426`. Version 0.10.78 (91); certificate verified against the installed OPPO APK.

## Installed-device results

Both phones now run 0.10.78 (91), with installed SHA-256 matching the built APK. Both passed Accessibility enabled/bound/not-crashed, overlay, notification listener, battery exemption, foreground agent service, and recent crash checks. OPPO briefly unbound during upgrade and rebound without any permission mutation. No device was force-stopped, no app data cleared, and no group send forced.

TPS resumed an ordinary scheduled TikTok publication: render_ready at 14:27:19 UTC, VERIFIED at 14:28:46 UTC, DONE at 14:28:47 UTC (17:28 Kampala). This confirms recovery past the old storage failure for that attempt, not a guarantee about every future attempt.

OPPO diagnostic snapshot: 47 directory groups; 17 have promotion enabled, of which 12 are paused and five are not paused. The remaining 30 do not currently permit promotion. Preserved settings and earlier receipts were not reset. **Diagnostic limitation:** reasonCode currently defaults blank/unknown reasons to RECONCILIATION_UNRESOLVED, even on healthy/unattempted entries. Do not interpret the aggregate reason-code count as a count of actual uncertain transactions. Use paused, permissions, last checks and durable receipt evidence together.

OPPO's next observed recovery cycle on 0.10.78 contained seven unresolved-prior-effect holds, four exact-result-selection failures and one permission rejection. Two normal TikTok publications completed on OPPO after the update. Thus the WhatsApp mission is **not closed**.

Read-only inspection of current WhatsApp search confirmed an ellipsized result title accompanied by a full group-icon accessibility label and the expected contact-row parent. This single fixture does not prove the four configured failing names are valid. Do not replace exact matching with substring matching.

A subsequent diagnostic patch (not part of the 0.10.78 installation) distinguishes blank/no-failure reasons from reconciliation holds, counts actual unresolved ledger effects per target, reports directory resolver match count/ambiguity, last group-check outcome, and whether the saved name is truncated. No names, captions, or receipt bodies are exported. Source version reserved as 0.10.79 (92).

At approximately 15:02 UTC TPS disappeared from ADB; reconnect to its known endpoint returned Connection refused. This limits further observation, and does not negate the already captured verified publication. OPPO remained connected.

## Exact remaining blockers from installed 0.10.79

OPPO 0.10.79 (92) installed successfully, SHA-256 `fffcc1abdb2c7f8cfcb47a7005e65900cf4a6ef0882520cf85b616bd4a08dee9`; all service certificate checks passed. Its diagnostic export confirms, among 17 promotion-enabled entries: three truncated saved names, four ambiguous directory entries, one unmatched directory entry, and eight entries with actual unresolved receipts. Categories overlap. Twelve entries remain paused. Historical receipt counts are scoped by legacy target name and must not be summed across duplicate entries as distinct receipts.

The three truncated names need full identity restoration against a verified route or explicit owner correction; prefix matching alone cannot transfer send authority. Ambiguous entries cannot be merged solely because display names match. Unresolved effects need attempt-specific delivery evidence or an explicit recorded owner decision; a past same-caption message is insufficient.

Follow-up source fixes add complete group-icon name discovery (and prevent a missing group filter from importing personal chats as groups) and permit short exact names for group-only directory queries while retaining uniqueness and person-query restrictions. These follow-up source fixes are under test and are not included in build 92.

## Evening reconnection — supersedes earlier device versions

Both phones now report 0.10.83 (96), deployed by the subsequent YouTube repair work. The version-93 APK was built successfully (SHA-256 b72db5550c0b8ccebffdf3f380aa0690cac2018aca5bcccef7aa69dff08e13e7) but was not installed by this review. Do not downgrade either phone. The build-96 snapshot contains byte-identical current WhatsApp target matching, accessibility actions, contact directory, diagnostics, recovery policy/state and diagnostic receiver source; it incorporates our final short-name/discovery fixes. Build-96 APK SHA-256 is cd643b12837ceabd95a963b296b6f967d8292e29b4d99ab3c1407558fbf931bb.

TPS is again connected at 192.168.1.66:5555. Its current build segment contains 13 DONE TikTok publications; the latest verified receipt is 20:54:16 UTC / 23:54:16 Kampala on 28 September. Accessibility is bound, not crashed. This demonstrates sustained posting recovery, although other modules still report separate failures.

OPPO reconnected at owner-supplied port 39929. Accessibility is bound, not crashed. Fresh group diagnostics: 17 promotion-enabled entries, 12 paused, three truncated saved names, four ambiguous directory entries, zero directory no-matches, nine entries with unresolved receipts (categories overlap). Short-name matching no longer reports an unmatched entry. Three search-surface failures still occur in its current build segment; manual read-only inspection reached home and global search successfully, so the intermittent failure remains open. No group delivery was forced or historic receipt cleared. Inspection pause was released.

Do not certify all groups fixed or the client rollout ready. Use `NEXT-ACTIONS.md` with the newer `oppo-group-diagnostics96.json`; older counts and version notes above are chronological evidence only.
