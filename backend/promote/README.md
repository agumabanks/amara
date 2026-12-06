# Promote outcome JSON logs

`observability.patch` retains the bounded controller and regression-test changes applied to the Cards Laravel app on 6 December 2026. It is not a migration or a second API. The existing authenticated, shop-bound `/api/agent/events` ingestion remains authoritative. Apply only to the matching Cards controller baseline; review the diff before deployment.

New, accepted campaign outcomes write one JSON record to the rotating `storage/logs/amara-promote.json-YYYY-MM-DD.log` file, retained for 14 days. Replayed events do not produce duplicate records. The record includes opaque work/campaign identities, stage codes and slot counters; it excludes captions, contacts, product text and credentials. Failure of the secondary file sink does not undo a durable database acknowledgement. Historical events are not backfilled.

The Android outbox adds campaign facts only when the persisted campaign and scheduled work key match; signed-shop and tenant binding checks remain required. A missing signed shop can prevent an event upload, so local slot receipts must also be checked during acceptance.

Validation on the Cards app: `vendor/bin/phpunit tests/Feature/AmaraEventIngestionTest.php tests/Feature/AmaraDeviceManagementTest.php tests/Feature/AmaraConsoleTest.php tests/Feature/AmaraControlCenterTest.php tests/Feature/AmaraHeartbeatRoutesTest.php` passed 60 tests / 387 assertions. A private real-formatter probe also confirmed JSON output; fixtures did not enter production event storage. Phone campaign acceptance is recorded separately from these server tests.

## Console delivery summary

`console-progress.patch` records the related live Cards read-model and presentation update. `console-progress-files.json` identifies the exact file baseline and applied content. Campaign nodes show the received verified count first, with receipt identifiers and the original reported campaign state in expandable details. The delivery summary distinguishes all ads verified, resolved slots with holds or misses, and unresolved delivery evidence. It requires complete integer counters whose sum matches the plan; partial or inconsistent snapshots retain an unknown delivery summary. Zero counters are omitted from the compact view, while missing counters remain visible as unknown. Both the phone occurrence time and Cards receipt time are exposed. An active snapshot is labelled “Reported active” because it may precede the phone’s terminal state; an expiry event is still needed for lifecycle freshness.

The projection reads existing events and preserves their stored facts. Validation passed 67 related Laravel tests / 443 assertions, including seven counter and evidence-state cases. JavaScript syntax also passed `node --check public/js/amara-control-center.js`. Static asset URLs already include their modification time for cache refresh.
