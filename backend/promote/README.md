# Promote outcome JSON logs

`observability.patch` retains the bounded controller and regression-test changes applied to the Cards Laravel app on 6 December 2026. It is not a migration or a second API. The existing authenticated, shop-bound `/api/agent/events` ingestion remains authoritative. Apply only to the matching Cards controller baseline; review the diff before deployment.

New, accepted campaign outcomes write one JSON record to the rotating `storage/logs/amara-promote.json-YYYY-MM-DD.log` file, retained for 14 days. Replayed events do not produce duplicate records. The record includes opaque work/campaign identities, stage codes and slot counters; it excludes captions, contacts, product text and credentials. Failure of the secondary file sink does not undo a durable database acknowledgement. Historical events are not backfilled.

The Android outbox adds campaign facts only when the persisted campaign and scheduled work key match; signed-shop and tenant binding checks remain required. A missing signed shop can prevent an event upload, so local slot receipts must also be checked during acceptance.

Validation on the Cards app: `vendor/bin/phpunit tests/Feature/AmaraEventIngestionTest.php tests/Feature/AmaraDeviceManagementTest.php tests/Feature/AmaraConsoleTest.php tests/Feature/AmaraControlCenterTest.php tests/Feature/AmaraHeartbeatRoutesTest.php` passed 60 tests / 387 assertions. A private real-formatter probe also confirmed JSON output; fixtures did not enter production event storage. Phone campaign acceptance is recorded separately from these server tests.
