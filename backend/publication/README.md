# Staged YouTube coordination source

This tracked source is a proposed server change, not deployed code. Tests bootstrap a minimal app here with an in-memory SQLite database; they do not boot production or migrate live data. PHP dependencies are read from the installed VPS vendor directory. Run from canonical: `/var/www/cards.sanaa.ug/vendor/bin/phpunit -c backend/publication/phpunit.xml`.

Version1 clients and all legacy uncertain claims retain their channel-wide holds. Version2 identifies exact work, media and semantic content, serializes active preparation/upload, and retains finished uncertainty permanently as an item quarantine. No legacy hold or record is cleared by the additive migration. Version2 requires explicit server acknowledgement; app changes fail closed on the deployed version1 service. Deployment and any APK installation remain separate from engineering tests.

The composer manifest/lock and public model/base-controller/migration fixtures retain the VPS dependency and test-support baseline. Do not run the root application composer scripts from this staged directory; tests use already installed locked vendor dependencies. Generated bootstrap caches are ignored.

The staged coordinator also enforces a maximum of two consumed claims per rolling
24 hours for each registered channel under its existing channel row lock. ACTING,
UNCERTAIN and VERIFIED consume capacity using updated_at; late proof extends the
reservation conservatively. PREPARING, EXPIRED and proven NOT_DISPATCHED do not.
New clients require youtube_quota_version=1 and youtube_24h_cap in1..2 on acquire
and arm. Missing acknowledgement never authorizes a trigger; only proven unused
preparation can be released. This source is not deployed. Registered handle/grant
identity is not independent proof of immutable account mapping or rename safety.
Deployment, database concurrency/performance, account binding and phone acceptance
remain separate gates. Test bootstrap creates its ignored cache in fresh worktrees.
