# Device-first execution and catalogue coverage

Continuation after rate-limit interruption, 2026-09-29. Repository: `/var/www/cards.sanaa.ug/Sanaa-Agent` on `sanaa-vps`. Existing dirty changes preserved; no release deployed.

## Implemented

- `BackgroundSyncRunner` admits one bounded coroutine per runner, immediately returns control to the caller, preserves cancellation, and allows later retries after failure/completion.
- `AgentRuntime` now completes local initialization and starts the work loop before requesting cloud restore/configuration/backup. The background sync job has a two-minute budget. Each operation catches recoverable failure independently; backup success timestamps still require the existing server acknowledgment.
- `WorkExecutor` requests background sync without occupying the device execution lane for HTTP. Its outcome explicitly says request accepted/already active; it does not claim an uploaded backup.
- `AgentService` starts its phone-access watchdog without waiting for registration/configuration, and wakes local work on restored connectivity before telemetry upload.
- `AgentHealthMonitor` completes local recovery and health checks without inline backend readiness, configuration, heartbeat or bulk event requests. Runtime callbacks perform them in bounded background jobs. Heartbeat acknowledgment advances its timestamp only after a successful response.
- OpenCode LongCat 2.5 Preview implemented `GrowthStore.verifiedHistory` and `unresolvedListingIds`. Reviewed and integrated directly into WhatsApp-group/TikTok product selection. Failed/prepared/headline-rejected attempts no longer count as verified coverage. Never-attempted eligible items get an opportunity first, then old unsuccessful attempts; uncertain deliveries are excluded pending reconciliation. Existing attempt history and side-effect receipts remain intact.

## Verification

Focused BackgroundSyncRunner, GrowthStoreAudience, GrowthPolicy and AgentServiceForeground tests passed. After the final health callback changes, the complete `:app:testDebugUnitTest` suite and `:app:compileReleaseKotlin` passed together in 3m 46s. `git diff --check` passed. These checks do not certify a signed package, live publication or continuous device operation.

Read-only device check: OPPO `192.168.1.65:37659`, installed version `0.10.84`/97, Accessibility enabled but crashed and unbound. TPS was absent from the current ADB list. No app data, permission or account was changed, and no public post/customer message was sent.

## Remaining work

- Restore OPPO's actual Accessibility service via an owner-visible recovery path and verify after installing a reviewed build with the appropriate existing certificate.
- Run YouTube and permitted WhatsApp group live scenarios and reconciliation gates. Test universal device claims against a device matrix; the current build only packages arm64-v8a.
- Test background sync against a real outage and restart. Existing `AgentEventOutbox` retains acknowledged-binding events until server ack, but currently declines events before server binding exists. Local execution ledgers still retain evidence; future deferred-binding event capture must preserve the original shop rather than assign old events to a new shop.
- Legacy module `BackendSync.log` calls still perform HTTP inline. Inspect active call paths and migrate to a durable export outbox without dropping redaction/consent or confusing queued with delivered.
- Health snapshots are retried at later sweeps; a durable, bounded historical device-stat outbox is still needed if every offline sample must be retained.
- The separate WhatsApp forced-outage/manager-answer integration test, signed release and 24-hour/seven-day observations remain open.
- New Android lifecycle blocker: AgentService is declared/started as `dataSync` while intended to remain available continuously. Android 15+ applies a six-hour-in-24-hour budget to that type. This is separate from the OPPO's current unbound state. Review the actual service use case, bounded background work and appropriate service declaration; do not claim universal 24/7 support or assume changing a manifest grants Play approval. Official sources: https://developer.android.com/about/versions/15/behavior-changes-15 and https://developer.android.com/develop/background-work/services/fgs/service-types .

OpenCode's earlier bounded Nemotron attempt produced no changes; the short LongCat retry completed the two query methods. Its shell could not find apply_patch, so it used its built-in edit tool. All integration, background execution changes and added behavioral tests were implemented and reviewed by the primary agent.
