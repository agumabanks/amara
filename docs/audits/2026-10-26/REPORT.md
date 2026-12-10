# Repository and WhatsApp audit — 2026-10-26

## A. Executive summary

**Release readiness remains blocked.** The audit found and repaired a reproducible duplicate-send race, unsafe phone-send navigation, false attachment verification, missing remote dispatch guards, a broken Flutter/native status method, hidden-tab update traffic, and backend configuration/binding defects. **18 findings: 8 High, 9 Medium, 1 Low; 10 fixed and locally verified, 2 fixed but unverified, 6 unresolved.** No Critical finding was confirmed.

WhatsApp is Android notification and Accessibility automation for **`com.whatsapp`**. There is no WhatsApp Cloud API, Baileys/Twilio session, webhook receiver or provider callback worker in the inspected implementation. Account login belongs to the installed WhatsApp app. JVM/widget results establish local contracts, while actual recipient delivery, UI layout compatibility and restart/soak reliability remain open.

The complete tracked inventory contains **1,049 paths**. The audit also included incoming untracked source and historical reports: **1,451 readable text files** were pattern-scanned. Current application sources include **377 production Kotlin files, 355 Kotlin test files, 25 Dart application files and 27 Dart test files**. This is a repository-wide inventory and risk-focused execution audit; binary artifacts, Git history, every possible UI layout and every business scenario were not exhaustively verified.

The workspace already contained **195 modified files and 334 untracked entries** on `main`. Existing work was retained. Audit edits are described separately below; the total Git diff includes substantial earlier work. No commit, push, deployment, APK installation, production service restart, credential rotation, real outbound message or production database mutation was performed.

## Workspace and tooling evidence

- `pwd` and `git rev-parse --show-toplevel` both returned `/var/www/cards.sanaa.ug/Sanaa-Agent`; branch `main...origin/main`.
- No applicable ancestor or repository `AGENTS.md` was found. README, RELEASE, Gradle/Flutter manifests, CI, staging dependency notes, tracked inventory and incident reports were read.
- Source reads, directory listing, shell execution and exit/output capture worked. No IPC/code-mode/IDE failure was observed.
- Initial Gradle attempt failed with `java.io.FileNotFoundException: /root/.gradle/wrapper/dists/gradle-8.12-bin/cetblhg4pflnnks72fxwobvgv/gradle-8.12-bin.zip.lck (Read-only file system)`. Authorized execution resolved cache access. Offline resolution then reported Android plugin `com.android.application` 8.9.1 unavailable; an authorized online run resolved it.
- Flutter/Dart initially failed updating `/opt/flutter/bin/cache/engine.stamp` on the read-only filesystem. Authorized SDK-cache access resolved that limitation.
- Gradle then failed because `flutter_ui/.dart_tool/package_config.json` was missing. `flutter pub get` restored generated dependency configuration without changing the tracked dependency manifests. The initial 6,115 analyzer diagnostics were dependency-resolution fallout; they were not classified as 6,115 application defects.
- Initial ADB access failed connecting to `tcp:127.0.0.1:5038` with `Operation not permitted`. Authorized read-only ADB access succeeded.
- The isolated PHP harness initially resolved host paths incorrectly; its Composer mappings were normalized and its TestCase explicitly bootstrapped the temporary copy. The first working run exposed missing test migrations. A later OpenSSL random-state error was environmental and resolved by `RANDFILE=/tmp/sanaa-audit-php/openssl-random`.

## Architecture map

```mermaid
flowchart TD
    UI[Flutter UI and MethodChannel] --> MAIN[MainActivity / owner commands]
    NOTIF[Android NotificationListener] --> PARSE[WhatsApp parser and origin registry]
    PARSE --> INBOUND[InboundWorkProposer]
    BOOT[BootReceiver and WorkManager] --> LOOP[AgentRuntime / AmaraWorkLoop]
    INBOUND --> QUEUE[SQLite WorkQueue / admission backlog]
    QUEUE --> LOOP
    MAIN --> EXEC[AutonomyController / WorkExecutor / workflows]
    LOOP --> EXEC
    EXEC --> CONV[HumanConversationEngine / promotions / follow-ups]
    CONV --> MODEL[Groq / signed Terminal catalogue]
    CONV --> TX[SideEffectRunner: authority, scope, atomic dispatch]
    TX --> UIACTION[AccessibilityActions: exact target and controls]
    UIACTION --> WA[Installed WhatsApp app]
    WA --> VERIFY[Target-bound UI observation]
    VERIFY --> STORE[Ledger / drafts / ChatStore / review state]
    STORE --> QUEUE
    LOOP --> BACKEND[BackendSync / durable event outbox]
    BACKEND --> PHP[External Cards Laravel host; staging overlay here]
```

| Area | Entry points / dependencies / boundaries |
| --- | --- |
| Android host and UI | `MainActivity`, `flutter_ui/lib/main.dart`, `bridge/agent_channel.dart`; settings, permissions, contacts, owner commands, Doctor and work dashboards. Native handler typo prevented `autonomyStatus` calls. |
| Long-running runtime | `AgentService`, `AccessibilityAgentService`, `AgentNotificationListenerService`, `BootReceiver`; foreground registration precedes asynchronous durable initialization. WorkManager workers wake the governed loop. |
| Scheduling and work | `core/work/AmaraWorkLoop`, `WorkExecutor`, `WorkQueue`, `DailyPostingStore`, `InboundAdmissionBacklog`, `WorkSources`; due times, capability requirements, quiet hours, consent, screen lease, backoff and review state. |
| Authorization and effects | `OwnerPower`, `SecureConfig`, contact permissions/revocations, signed `TerminalShopIdentity`, capability catalog, approvals and `SideEffectRunner`; remote holds now checked at owner dispatch and shared pre-act boundary. Already-dispatched actions cannot be recalled. |
| Storage | App-private SQLite databases: `AmaraMemory` ledger/approvals, `ChatStore`, `WhatsAppReplyStore`, directory/work/group stores and event outbox. Credentials use encrypted preferences; operational SQLite is not represented as encrypted at rest. Android backup is disabled. |
| External HTTP | `BackendSync`, `SokoApiClient`, `GroqClient`, cancellable exchanges and model schemas; explicit HTTP timeout/error paths and mocked HTTP tests. Catalogue data is bound to Terminal's signed shop assertion. These services are dependencies of replies and promotions. |
| Other application modules | TikTok community/posting/stories, YouTube Shorts, Instagram, marketplace research, commerce/revenue, manager consultations, commitments/reminders, artifacts, contacts, recovery and health reporting. Their unit coverage participates in the broad Android suite; live third-party UI behavior was not certified. |
| Native code | `app/src/main/cpp` JNI parser/scheduling/media glue and CMake build; packaged by Android debug build. |
| PHP staging | `amara-intel-staging` contains controllers, fleet/admin UI, services, model extensions, migrations and tests. Controller methods cover pairing, registration, config/status/heartbeat, memory, signed shop observation and Soko reads. Bearer-token checks use hashes; admin commands and shop assertions depend on the compatible Cards host. Routes/bootstrap/Composer project are external. |
| TypeScript scaffold | Incoming `services/live-commerce` contains one `src/config.ts`, package/compiler manifests, model metadata and placeholder Compose dependencies. No running server, webhook/queue implementation or tests were discovered. It is not the WhatsApp transport. |
| CI and release | Gradle tests, Flutter analyze/test/format and source gates run in CI. Android lint and staging PHP are absent. Traceability is informational and suppresses failure; signed release evidence is a separate gate. Gradle wrapper 8.12, Android plugin 8.9.1, Kotlin 2.1.0; Flutter SDK constraint Dart ^3.9.0. |

## B. Blocker register

“Fixed and verified” means the stated local defect/contract passed the listed checks. It does not mean a live customer message was sent. Per-device or database-contention uncertainty is retained explicitly.

### F01 — High — Duplicate external dispatch after overlapping preflights

**Status: fixed and verified.** Source: `SideEffectRunner.execute / AmaraMemory.beginSideEffectAct`. SQLite regression reproduced 2 sends for 1 key before fix; overlapping-preflight and separate-helper CAS tests now pass. Atomic database CLAIMED -> ACTING; losing caller stops.

### F02 — High — Remote hold bypass through owner commands and side-effect dispatch

**Status: fixed and verified.** Source: `SecureConfig.remoteWorkBlocker / AgentRuntime.sideEffects / AutonomyController.execute`. Three runtime/SQLite tests pass: all external capabilities, direct owner commands, hold arriving during preflight. Config sync retains independent owner gate.

### F03 — High — Phone-target send typed into unverified foreground UI

**Status: fixed and verified.** Source: `AccessibilityActions.sendToWhatsAppPhone / WhatsAppPhoneDispatch.send`. Replaced wa.me plus generic EditText/Send with normalized phone, exact phone verification and exact WhatsApp composer/send path. Two success/refusal/error propagation tests pass; no live send.

### F04 — High — Attachment verification accepted unrelated delivery ticks

**Status: fixed and verified.** Source: `TargetBoundVerifiers.verifyAttachment / AccessibilityActions.verifyCaptionedPhoto / WhatsAppPhotoVerification`. Captioned photos require exact chat, visible read-only full caption, photo and supported status from one row. Captionless/unsupported attachments remain uncertain. Two rule tests pass; no server/media-byte proof claimed.

### F05 — High — Origin navigation reused matching labels/text without opening origin route

**Status: fixed but unverified.** Source: `AccessibilityActions.openWhatsAppOrigin`. Removed early return based on labels/text before route launch. Existing route recovery/identity tests pass, but equal-name/equal-text live routing was not reproduced on the installed build. Requires controlled notification/device verification.

### F06 — High — Memory backup could overwrite concurrent remote command JSON

**Status: fixed but unverified.** Source: `AgentController.saveMemory / AmaraRemoteCommands.issue`. Both writers now acquire the device-row lock before reading configuration. Isolated backup preservation test passes; PostgreSQL concurrent-process serialization remains unverified.

### F07 — High — Advertised API 24 compatibility fails Android lint

**Status: unresolved.** Source: `app/build.gradle and app/src/main Kotlin`. Fresh lint: 472 errors (464 NewApi, 8 WrongConstant), 285 warnings. Choose supported OS policy; add guards/desugaring and review flag mappings. A debug build is insufficient proof.

### F08 — Medium — Catalogue read mutated shop identity outside binding history

**Status: fixed and verified.** Source: `AgentController.sokoData`. Removed identity mutation from the read endpoint. Isolated regression verifies signed query scope remains separate from observed shop and binding revision; authenticated observeShop remains the writer.

### F09 — Medium — Flutter autonomyStatus has no matching native handler

**Status: fixed and verified.** Source: `MainActivity.configureFlutterEngine`. Corrected autonomzStatus typo. Initial full Android run had two related parity failures. Final full-suite result is recorded in verification; status handler still uses cached lightweight state.

### F10 — Medium — Hidden Settings tab triggered app-update requests

**Status: fixed and verified.** Source: `SettingsScreen._checkAppUpdate / didUpdateWidget / didChangeAppLifecycleState`. Added active/resumed guards and one-time deferred startup check. Existing lifecycle regression passes; full Flutter suite passes 64 tests.

### F11 — Medium — Test fixtures failed to track implemented startup and database schema

**Status: fixed and verified.** Source: `FlutterBridgeParityTest / AmaraDeviceManagementTest / AgentControlConcurrencyTest`. PHP test setup now applies two existing heartbeat migrations; fixed invalid PHP method identifier. Structural startup check follows foreground async helper; behavioral startup test remains. Placeholder concurrency assertions are not treated as concurrency evidence.

### F12 — Medium — Fleet UI stated desired lockout as observed enforcement

**Status: fixed and verified.** Source: `amara-fleet-graph.js`. Relabeled field Requested system access, with Lock requested / Enable requested. Node syntax check passes. No acknowledgement/freshness UI was invented; desired configuration is explicitly labeled.

### F13 — Medium — Backend fleet UI tests fail against isolated host integration

**Status: unresolved.** Source: `AmaraDeviceManagementTest and host Laravel/Filament dependencies`. 23 tests: 20 pass, 3 fleet/sidebar/filter UI failures, no errors after isolated OpenSSL random-state path. Determine UI contract versus stale assertions using a pinned compatible backend.

### F14 — Medium — Release gates and backend integration are incomplete

**Status: unresolved.** Source: `.github/workflows/ci.yml / amara-intel-staging / mission traceability`. CI omits Android lint and staging backend. Full local traceability fails on 12 legacy reachability rows and a stale declared test total; CI ignores this audit exit status. Backend has no standalone bootstrap/Composer contract; placeholder concurrency fixture is insufficient. Integrate real isolated gates before release.

### F15 — Medium — Live-commerce scaffold cannot build or run its advertised checks

**Status: unresolved.** Source: `services/live-commerce/package.json / tsconfig.json / compose.test.yaml`. Build reproduces invalid ES2022.dom lib and commonjs/bundler conflict. Test/lint tools absent in dependency-free check; no test files or server entrypoint, lockfile or ESLint config discovered. Compose mock is explicitly a placeholder; no containers started.

### F16 — Medium — Current runtime delivery and historical WhatsApp holds remain unverified

**Status: unresolved.** Source: `Existing device evaluation exports / group-reliability mission notes`. Installed 0.10.282 differs from checkout 0.10.232. Existing journal exports end Oct 22; 200-event sample has one skipped WA_BROADCAST and no external-effect receipt. No production data/holds changed; no live messages or restart. Reconcile original immutable receipts with controlled evidence.

### F17 — Low — Flutter lint and format gates fail

**Status: fixed and verified.** Source: `flutter_ui/lib and flutter_ui/test`. 12 safe Dart fixes in 8 files, formatting of 11 files. Final analyzer clean, format check reports 52 files / 0 changes; Flutter suite passes 64 tests.

### F18 — High — Legacy text-Status verification lacks publication-surface proof

**Status: unresolved.** Source: `AccessibilityActions.postWhatsAppTextStatus / TargetBoundVerifiers.verifyWhatsAppStatus`. Text Status uses chat-composer dispatch and generic publication matching rather than the media-Status owner/freshness rule. Source confirms a matching WhatsApp screen can satisfy the verifier without owner/read-only/freshness facts. Exact text-Status UI fixtures and a dedicated composer/verifier are required; no live reproduction/send authorized.

## Previous blockers rechecked

| Previous report / problem | Current evidence and classification |
| --- | --- |
| 2026-09-27 audit: API 24 incompatibility | **Confirmed, unresolved (F07)**. Fresh lint increased to 472 errors; 464 NewApi and eight WrongConstant diagnostics. These are static findings, not 472 observed crashes. |
| 2026-09-27: remote lockout bypass | **Confirmed, locally resolved at dispatch boundaries (F02)**. Runtime tests cover direct commands, all external capabilities and a hold arriving during preflight. In-flight platform actions remain irreversible. |
| 2026-09-27: backup/config lost update | **Confirmed in source, lock protocol repaired (F06)**. Functional SQLite preservation passes; PostgreSQL contention remains unverified. |
| 2026-09-27: desired lockout labeled observed state | **Confirmed, display corrected (F12)**. The field now explicitly describes requested access. Full acknowledgement/freshness UI is not implemented here. |
| 2026-09-27: boot scheduling suppresses future clock changes | **Already repaired in pre-existing work**: `BootReceiver` resets its scheduling flag in `finally`. Existing boot tests are included in the final suite. No new boot fix or device reboot is claimed. |
| 2026-09-27: read endpoint bypasses binding history | **Confirmed, resolved locally (F08)**. Read-only signed scope no longer updates observed shop. |
| 2026-09-27: CI coverage gaps | **Still open (F14)**. No green-release claim is based on the informational traceability job. |
| `mission/amara-whatsapp-deep-repair.md`: unproven send hidden by completed queue work | Earlier changes are present: bounded observation, row-bound text/tick checks, uncertainty preservation, immutable drafts and NEEDS_REVIEW. Existing local tests exercise these contracts. The historical individual customer's outcome remains **unverified**, with no resend attempted. |
| `mission/amara-whatsapp-origin-groups.md`: equal-name chats share memory/navigation | Origin-scoped memory/queue and WhatsApp-owned PendingIntents exist and have local tests. A remaining pre-route UI shortcut was removed (F05). Fallback identity uses notification key when no shortcut exists; documentation's stronger event-scoped fallback claim still needs reconciliation with code. |
| September 28 group reliability notes: recovery amplification, uncertain receipts, truncation and directory ambiguity | Source has later recovery backoff, group-header/search helpers, reconciliation and review controls. Current on-device saved identities/receipts were not exported afresh or altered. The historical nine unresolved group receipts and same-name directory issues are **unverified today**, not declared cleared by passing navigation tests (F16). |
| `whatsapp-delivery.xml`, `whatsapp-proof.xml` | Both discovered as ignored root-level August 20 captures. XML parses and exposes WhatsApp conversation/message/status IDs. These are old UI hierarchies, not JUnit reports or proof of delivery for current code. No personal text was included in audit artifacts. |

## C. WhatsApp flow coverage

| Flow and expected outcome | Actual entry point / execution and dependencies | Failure handling / tests / verification |
| --- | --- | --- |
| Installation, login, permissions | Installed `com.whatsapp`; Android Accessibility + notification listener; owner-assisted protected login/OTP/biometric screens. No cloud session credentials or QR session daemon here. | Permission/health/service tests and protected-screen logic exist. Device settings list both services enabled; Accessibility is bound and absent from the crashed set. A full service/account-login/restart certificate was not completed. |
| Incoming notification parsing | `AgentNotificationListenerService.onNotificationPosted` -> `WhatsAppNotificationParser.parseAll`; ignores summaries, extracts structured message sender/time, rejects owner messages and transport/media-placeholder events. | `WhatsAppDurabilityTest`, `WhatsAppNotificationParserTest`: bundled events, legacy sender, outgoing history, duplicates and nonconversation cases. No notification injected into the live device. |
| Origin identity and reconnect | `WhatsAppConversationRoutes.register/open`, `WhatsAppOriginRouteRecovery`, `AccessibilityActions.openWhatsAppOrigin`; creator-package checks, 24-hour route expiry, active-notification reconstruction and exact header/inbound text. | Identity/recovery/text tests cover case, group namespaces, missing/canceled routes, bounded waits and cancellation. Name/text shortcut removed; live duplicate-name proof remains open. Missing original tokens are held rather than reconstructed by guessed names. |
| Group listen/reply permissions | `InboundWorkProposer` -> directory/group settings -> listen history and topic/permission filters; receiving a notification does not authorize a group reply. | Group settings, origin identity, privacy and isolation tests. Saved directory ambiguity/truncated identities require exact owner/device evidence; no automatic merge. |
| Durable admission and deduplication | `InboundWorkProposer` -> `WorkQueue` + `InboundAdmissionBacklog`; signature-derived work keys, origin-scoped supersession, owner takeover delay and capacity blockers. | Work/admission/timing/integration tests exercise bounded queues, durability and review. Actual OS notification loss outside retained notifications remains unobservable here. |
| Reply preparation and conversation state | `WorkExecutor.executeWhatsAppReply` -> `HumanConversationEngine.processMessage`; exact visible inbound, signed shop, contact consent, prompt-injection guard, bounded Groq call, catalogue and immutable `WhatsAppReplyStore` draft. | Durability/draft/fallback/commerce/context/consent tests; HTTP mocks cover model/API behavior. Owner replies or changed visible thread hold stale drafts. No real model/provider request used as delivery proof. |
| Incoming missed call | Parser's exact missed-call classifier -> governed inbound work -> owner report; not an invented customer message or automatic call. | Parser and work tests; no live call. |
| Outgoing text: contact or origin | `HumanConversationEngine.sendMessage`, workflows and `AccessibilityActions` transaction scope -> shared ledger -> exact chat/composer/send resource -> target-bound bubble/status observation. | Side-effect, WhatsApp matching and hierarchy tests. Pending/failed/unknown markers never prove delivery; absent bubbles remain uncertain. “sent” is a transport state, not a guarantee the recipient read the message. |
| Outgoing phone destination | `sendToWhatsAppPhone` now uses `WhatsAppPhoneDispatch`, exact `openWhatsAppTarget` phone proof and guarded WhatsApp composer. | New tests cover malformed numbers, rejected navigation, normalized binding, dispatch failure and exception propagation. Real phone-info layouts remain unverified. |
| Concurrent sends and crash/retry safety | `SideEffectRunner` + SQLite ledger; one atomic dispatch winner, permanent no-auto-replay for acting/pending/uncertain/verified states, restart recovery in runtime. | New regression reproduced two sends before fix, one after; separate database helpers cannot reacquire ACTING. Existing transaction/persistence/recovery tests cover interruption and duplicates. Cross-process stress/24-hour soak was not performed. |
| Attachment / prepared group photo | MainActivity attachment bridge or `executeWhatsAppGroup` -> bound media/picker/preview send -> `verifyCaptionedPhoto`. Catalogue, group identity, schedule/consent and media preparation are dependencies. | Photo/picker/recipient/navigation tests; new rule rejects missing media, full-caption failure, wrong package/chat and unsupported states. Generic/captionless media has no safe proof contract and remains uncertain. Matching an old identical photo row still lacks provider ID/media-byte/time proof. |
| Scheduled group promotion/recovery | `WhatsAppGroupSource`, `WhatsAppGroupSettings`, group recovery policy and WorkExecutor; independent group cadence, caps, exact full-name identity, read-only recovery and immutable receipts. | Group source, binding, header, backoff, recovery and integration tests. Existing historical holds remain held; no backfill resend or bulk clearance. |
| Media Status | `WhatsAppStatusSource` -> `executeWhatsAppMediaStatus` -> share picker and final preview -> reopen own Status with caption/freshness observations. | Status source/navigation/picker/media-flow/freshness tests. UI observation is not independent media-byte/server evidence; no live publication. |
| Legacy text Status | Explicit work/owner action -> `postWhatsAppTextStatus` -> `verifyWhatsAppStatus`. It currently reuses chat-style composition and generic content matching. | Dedicated text composer/publication proof is missing (F18). Matching text in a WhatsApp view is insufficient; this path remains a release blocker. |
| Follow-ups, manager handoffs, reminders | WorkExecutor follow-up/reminder paths, manager consultations, ConversationEngine, MorningBroadcast and work sources; directory/contact scope, owner target, consent and transaction checks. | Follow-up identity/isolation, commitments/reminders, broadcast, manager and transaction tests. Live manager delivery and scheduler restart outcomes remain unverified. |
| Delivery/read/failure events | Observed from WhatsApp Accessibility row status; canonical transaction outcome and chat history updated after verification. | Sent/delivered/read versus pending/failed/unknown tests. There is **no independent provider webhook or later status-callback consumer**; late delivery/read changes are not a server-tracked lifecycle. |
| Templates, WhatsApp Business, inbound cloud webhooks, provider media API | No implementation found in the inspected runtime. `com.whatsapp.w4b` is not ingested by the notification listener. | Unsupported/not applicable to current architecture; not described as tested integrations. |
| Operational health/restart | AgentService, BootReceiver, WorkManager, permission manager, EvaluationJournal, work blockers and backend event outbox. | Local service/boot/recovery/outbox tests; bounded read-only logs and stale export sample only. No restart, permission toggle, install or soak intervention. |

## D. Changes made

- **Dispatch and routing:** `SideEffectTransaction.kt`, `AmaraMemory.kt`, `SecureConfig.kt`, `AgentRuntime.kt`, `AutonomyController.kt`, `AccessibilityActions.kt`; new `WhatsAppPhoneDispatch.kt` and `WhatsAppPhotoVerification.kt`. These implement atomic dispatch, remote holds, exact phone routing and narrower attachment evidence, and remove the pre-route origin shortcut.
- **Native/UI integration:** one handler-name correction in `MainActivity.kt`; lifecycle guard in `settings_screen.dart`.
- **Backend staging only:** `AgentController.php` shares the config writer's device lock and keeps catalogue reads from changing shop bindings; `amara-fleet-graph.js` labels requested access explicitly.
- **Regression coverage:** new `SideEffectDispatchRaceTest`, `RemoteDispatchGuardTest`, `WhatsAppPhoneDispatchTest`, `WhatsAppPhotoVerificationTest`; added backup/read-scope PHP regressions. Updated `FlutterBridgeParityTest` to follow the existing async service helper. PHP setup now applies two existing migrations; invalid method-name syntax corrected in the incoming concurrency fixture, without treating its placeholder assertions as proof.
- **Lint/format:** Dart fixes add braces and remove one redundant import (8 files); formatter updates 11 files. Formatting includes existing incoming work; no feature changes were introduced through formatter output.
- **Evidence:** this report, progress log, tracked-file inventory, sanitized blocker/runtime/lint/verification summaries and duplicate-dispatch reproduction.

**Migrations/configuration/operations:** no new migration or production schema change; the backend test fixture invokes migrations already present in the workspace, only against isolated SQLite. No dependency version was deliberately upgraded, no credential/config value was hardcoded, and no production setting was changed. Gradle/Flutter caches and generated ignored build files were used for verification. Audit-generated tracked Python bytecode was restored to its unchanged starting bytes; temporary TypeScript build artifacts created during checking were removed.

## E. Verification results

**Final Android run passed: 2033 tests in 357 suites; 0 failures, 0 errors, 0 skipped. Debug APK built successfully and was not installed.** Detailed results and APK checksum are in `android-verification.json`. Other results and diagnostic stages:

| Exact command / environment | Exit / result |
| --- | --- |
| `./gradlew --offline --no-daemon :app:testDebugUnitTest --tests '*WhatsApp*' --tests '*SideEffectTransaction*' --tests '*GroupBreakerIsolation*' --console=plain` | Initial sandbox cache-lock error; authorized offline run failed plugin resolution. |
| `./gradlew --no-daemon :app:testDebugUnitTest --tests '*WhatsApp*' --tests '*SideEffectTransaction*' --tests '*GroupBreakerIsolation*' --console=plain` | First failed at missing Flutter package config; after pub get, exit 0, 213 tests / 40 suites / no failures/errors/skips. |
| `flutter pub get` in `flutter_ui` | Exit 0; restored missing generated package configuration. |
| `./gradlew --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --console=plain` | Exit 1 at initial full suite: 2,029 tests / 2 parity failures; later tasks not reached. |
| `./gradlew --no-daemon :app:testDebugUnitTest --tests '*SideEffectDispatchRaceTest' --tests '*RemoteDispatchGuardTest' --console=plain` before atomic fix | Exit 1: 4 tests, 1 failure. Reproduced two actual fake dispatch invocations against one SQLite key. See `duplicate-dispatch-reproduction.json`. |
| `./gradlew --no-daemon :app:lintDebug :app:assembleDebug --continue --console=plain` | Exit 1 for lint: 472 errors / 285 warnings; `:app:assembleDebug` completed. This preceded the last dispatch changes; the final build is separately recorded. |
| `./gradlew --no-daemon :app:testDebugUnitTest --tests '*WhatsApp*' --tests '*SideEffect*' --tests '*RemoteDispatchGuard*' --tests '*FlutterBridgeParity*' --console=plain` | Exit 1: 226 tests, only stale startup structural assertion failed; race/phone/photo/remote tests all passed. Updated assertion follows foreground async helper. |
| `./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug --console=plain` | Exit 0: 2033 tests / 357 suites / no failures, errors or skips; debug APK built. No Android device/instrumentation tests are claimed. |
| `flutter analyze --no-pub` | After dependency restoration: 12 lint infos, exit 1. After bounded Dart fixes: exit 0, no issues. |
| `flutter test --no-pub --reporter expanded` | Initial exit 1: 63 pass / 1 Settings lifecycle failure. After fix: exit 0, all 64 pass. |
| `flutter test --no-pub test/dashboard_polling_test.dart --reporter expanded` | Exit 0, 3 lifecycle tests pass. |
| `dart fix --dry-run --code=curly_braces_in_flow_control_structures --code=unnecessary_import` and corresponding `--apply` | Exit 0; exactly 12 proposed/applied fixes across 8 files. |
| `dart format --output=none --set-exit-if-changed lib test` | First exit 1, 11 files needed formatting. After `dart format lib test`, exit 0, 52 files / 0 changes. |
| `bash mission/amara-complete-employee/scripts/check_side_effect_boundary.sh` | Exit 0; 15 annotated primitives, 377 production Kotlin source files on final source-gate run. It is a structural gate, not proof of every third-party UI behavior. |
| `bash mission/amara-complete-employee/scripts/check_evidence_redaction.sh` | Exit 0. Additional secret-pattern scan found only two synthetic redaction-test hits; binaries/history were not scanned. |
| `python3 -m unittest discover -s scripts/evaluation -p 'test_*.py' -v` | Exit 0, 4 collector tests pass; generated tracked bytecode restored afterward. |
| `php amara-intel-staging/tests/Feature/heartbeat_history_sqlite.php` | Exit 0; heartbeat retry identity, device isolation, capture ordering, unique constraint and migration rollback pass in standalone SQLite. |
| `php -l` for staging PHP files; `node --check amara-intel-staging/public/js/amara-fleet-graph.js` | Initial syntax error in incoming concurrency test method reproduced and corrected; syntax checks pass afterward. JS check exit 0. |
| `RANDFILE=/tmp/sanaa-audit-php/openssl-random APP_BASE_PATH=/tmp/sanaa-audit-php php /var/www/cards.sanaa.ug/vendor/bin/phpunit -c /tmp/sanaa-audit-php/phpunit-audit.xml --filter 'test_catalogue_read_cannot_change_observed_shop_outside_binding_history|test_memory_backup_preserves_remote_command_revision_and_hold|test_remote_command_ack_requires_matching_revision_and_both_control_states|test_signed_terminal_switch_updates_only_the_authenticated_device'` | Exit 0, 4 tests / 36 assertions. Temporary copied Cards app with staging overlay; SQLite in memory, array cache/session, no production env/cached config. |
| Same PHP command without filter, `--log-junit /tmp/sanaa-audit-php/results.xml` | Exit 1, 23 tests: 20 pass, 3 UI expectation failures, 0 errors. See `php-verification.json`. This does not prove PostgreSQL lock contention or a standalone backend checkout. |
| `npm run build`, `npm test`, `npm run lint` in isolated copy of live-commerce scaffold | Build exit 1 (TS6046, TS5095); test/lint exit 127 (missing vitest/eslint). No dependency installation, container start or scaffold rewrite. See `service-verification.json`. |
| `bash mission/amara-complete-employee/scripts/check_traceability.sh negative-fixture` | Exit 0: 23/23 independent defective matrices rejected. Synthetic checker fixtures are not application/device test evidence; temporary source probe was removed by harness cleanup. |
| `timeout 120s bash mission/amara-complete-employee/scripts/check_traceability.sh` | Exit 1: 12 legacy production-reachability rows (`conversationHistory`, `pollSoko`) and stale execution-log total (1,193 declared vs 2,033 fresh tests). No timeout; see `traceability-verification.json`. Existing mission claims were not edited to force a pass. |
| `git diff --check` | Exit 0 after removing one pre-existing whitespace-only line in a touched controller. Final review preserves all starting status entries and excludes audit-generated bytecode/service artifacts. |

### Operational evidence and limits

- Connected Android device reports Amara **0.10.282 / versionCode 300**, last updated October 22. Checkout manifest is **0.10.232 / 250**. WhatsApp is **2.26.41.77**. A source-to-installed-binary match was not established.
- Android settings list Amara notification and Accessibility components enabled. Corrected multiline `dumpsys accessibility` parsing confirms **Sanaa Agent enabled and bound, with no Amara entry in the crashed-services set**. The first nested-structure regex summary was inaccurate and was discarded. This is a point-in-time Accessibility observation, not a full permission/account/restart certificate; see `accessibility-observation.json`.
- Bounded `adb logcat -d -v brief -t 3000 SanaaInbound:I SanaaWorkExecutor:W SanaaAgent:E AndroidRuntime:E '*:S'` exited 0 with no matching application records. This is absence of evidence in the retained query, not a crash/delivery guarantee.
- Existing export path was discovered from `EvaluationJournal`: `/sdcard/Android/data/co.sanaa.agent/files/evaluation`. Export status reports last recorded data on October 22. An 8 MB journal read exceeded 40 seconds; a 200-record tail succeeded. Its time span was **October 22, 00:16:20–00:41:55 UTC**, with one WA_BROADCAST SKIPPED and no external-effect receipt. No fresh export was triggered.
- Parent Cards logging destination was discovered from `config/logging.php`, whitelisted LOG settings and the matching cached logging configuration: stack/single/debug, `storage/logs/laravel.log`. The final 2 MB span October 12–26. Five error records appeared; none establishes a current WhatsApp provider failure. A missing Livewire `_xNonExist` method in an older record is not proof of a WhatsApp defect. Counts/checksums/timestamps were retained, without customer content. The deployed parent host differs from this staging overlay.
- Provider dashboards do not apply to this Android-only WhatsApp transport. WhatsApp server IDs, cloud delivery receipts and independent media-byte identity are unavailable to these tests. Production PostgreSQL contention, full fresh device export, matching APK installation, controlled notifications/messages and unattended soak were not performed.

## F. Remaining risks and concrete next actions

1. **F07:** settle the supported Android OS range, repair the 464 API compatibility and eight constant errors, and gate Android lint in CI. Do not baseline-away errors to claim compatibility.
2. **F18:** build a dedicated text-Status composer and own-published/read-only/freshness verifier from actual text-Status fixtures. Keep this path unqualified until verified; a matching screen label is insufficient.
3. **F05/F16:** use an authorized controlled account/device and matching build to prove origin routing with duplicate names and repeated text, current phone/group layouts, owner takeover and listener reconnect. Preserve uncertain receipts; reconcile original attempt, destination, content/media and time without resending old work.
4. **F06:** exercise backup versus pause/lock commands concurrently on an isolated PostgreSQL database, verifying revision/lock preservation under both interleavings. The code now shares the writer lock, but SQLite does not certify PostgreSQL contention.
5. **F13/F14:** pin the compatible Laravel/Filament integration, resolve the three fleet UI expectation failures, replace placeholder concurrency assertions with real database races, and add backend/lint/traceability gates to CI. Keep desired configuration distinct from acknowledgements and fresh observed state.
6. **F15:** decide whether the live-commerce scaffold is intended to become runnable. Correct compiler configuration, install/pin declared tools, add real tests/entrypoint and replace the Compose placeholder before treating it as an integration.
7. Complete release signing/traceability and a fresh version-matched, read-only operational certificate before any authorized deployment or live delivery test. Local test success cannot settle historic sends or certify an unattended day.

See `PROGRESS.md`, `blockers.json` and the adjacent sanitized evidence files for the retained audit trail.
