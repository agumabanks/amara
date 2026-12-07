# Promote outcome JSON logs

`observability.patch` retains the bounded controller and regression-test changes applied to the Cards Laravel app on 6 December 2026. It is not a migration or a second API. The existing authenticated, shop-bound `/api/agent/events` ingestion remains authoritative. Apply only to the matching Cards controller baseline; review the diff before deployment.

New, accepted campaign outcomes write one JSON record to the rotating `storage/logs/amara-promote.json-YYYY-MM-DD.log` file, retained for 14 days. Replayed events do not produce duplicate records. The record includes opaque work/campaign identities, stage codes and slot counters; it excludes captions, contacts, product text and credentials. Failure of the secondary file sink does not undo a durable database acknowledgement. Historical events are not backfilled.

The Android outbox adds campaign facts only when the persisted campaign and scheduled work key match; signed-shop and tenant binding checks remain required. A missing signed shop can prevent an event upload, so local slot receipts must also be checked during acceptance.

Validation on the Cards app: `vendor/bin/phpunit tests/Feature/AmaraEventIngestionTest.php tests/Feature/AmaraDeviceManagementTest.php tests/Feature/AmaraConsoleTest.php tests/Feature/AmaraControlCenterTest.php tests/Feature/AmaraHeartbeatRoutesTest.php` passed 60 tests / 387 assertions. A private real-formatter probe also confirmed JSON output; fixtures did not enter production event storage. Phone campaign acceptance is recorded separately from these server tests.

## Console delivery summary

`console-progress.patch` records the related live Cards read-model and presentation update. `console-progress-files.json` identifies the exact file baseline and applied content. Campaign nodes show the received verified count first, with receipt identifiers and the original reported campaign state in expandable details. The delivery summary distinguishes all ads verified, resolved slots with holds or misses, and unresolved delivery evidence. It requires complete integer counters whose sum matches the plan; partial or inconsistent snapshots retain an unknown delivery summary. Zero counters are omitted from the compact view, while missing counters remain visible as unknown. Both the phone occurrence time and Cards receipt time are exposed. An active snapshot is labelled “Reported active” because it may precede the phone’s terminal state; an expiry event is still needed for lifecycle freshness.

The projection reads existing events and preserves their stored facts. Validation passed 67 related Laravel tests / 443 assertions, including seven counter and evidence-state cases. JavaScript syntax also passed `node --check public/js/amara-control-center.js`. Static asset URLs already include their modification time for cache refresh.

## Uploaded offer library

The Cards controller lives under `app/`. Load `asset-routes.php` inside the authenticated-by-controller, throttled agent route group. The PHP worker needs PDO SQLite, FFmpeg, ffprobe and DejaVu Sans. Apply the route-specific upload limits in `upload-location.nginx` so PHP can accept a 40 MiB asset plus multipart overhead. Originals and renditions are stored under Laravel’s private storage directory.

Each signed seller has a 2 GB allowance. The verified seller ID determines the storage account, and the verified shop ID partitions offers. Set `amara.promote_storage_by_seller.<seller ID>` in trusted server configuration to change an entitlement. The app cannot set quotas. Lowering a quota preserves existing files and prevents additional media from exceeding the limit. The totals cover logical media bytes.

Run the HTTP and media tests from the Cards Laravel root with its PHPUnit configuration and pass the absolute path to this directory’s `tests` folder. Fixtures have independent identities, temporary directories and an in-memory application database.


## Version 2 reviewed exports

Deploy `PromoteFrame.php` alongside `PromoteCreativePreparation.php`, `PromoteAssetLibrary.php` and the controller before installing build 451. `layout_version=2` selects the fixed geometry contract and validated per-scene framing/trim. Omitted version fields retain the legacy renderer. The native and PHP geometry contract is checked by tests against `app/src/test/resources/promote-layouts.json`.

Modern uploads include `portrait_asset` and the primary approved MP4, with a combined 40 MiB bound. Both exports are decoded and checked; they are stored without re-encoding. Groups bind to the primary bytes; Status, TikTok and Reels bind to the approved portrait bytes. Shorts still uses the separate link-free title/price card. The response includes `portrait_approved` and the actual `status_digest`. No schema migration or historical rendition rewrite is required. Old offers and installed clients keep their existing bindings.

Preview requests do not create an offer or campaign. Background removal is not enabled in this increment; the provider's server-side authentication contract must be verified first.
