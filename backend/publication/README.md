# Staged YouTube coordination source

This tracked source is a proposed server change, not deployed code. Tests bootstrap a minimal app here with an in-memory SQLite database; they do not boot production or migrate live data. PHP dependencies are read from the installed VPS vendor directory. Run from canonical: `/var/www/cards.sanaa.ug/vendor/bin/phpunit -c backend/publication/phpunit.xml`.

Version1 clients and all legacy uncertain claims retain their channel-wide holds. Version2 identifies exact work, media and semantic content, serializes active preparation/upload, and retains finished uncertainty permanently as an item quarantine. No legacy hold or record is cleared by the additive migration. Version2 requires explicit server acknowledgement; app changes fail closed on the deployed version1 service. Deployment and any APK installation remain separate from engineering tests.

The composer manifest/lock and public model/base-controller/migration fixtures retain the VPS dependency and test-support baseline. Do not run the root application composer scripts from this staged directory; tests use already installed locked vendor dependencies. Generated bootstrap caches are ignored.
