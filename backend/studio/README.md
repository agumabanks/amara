# Soko catalogue galleries for Amara

The Cards read repository adds an ordered `studio_gallery_urls` array to each published product and service in the existing authenticated shop scope. The cover comes first. Products use the seller’s ordered upload IDs. Services combine the saved gallery with ordered image entries in `service_offering_media`. Only upload IDs on the scoped page are resolved. Existing `image_url` and `gallery_urls` fields retain their original meaning.

The patch records the Cards change. It requires the Soko service gallery column and media table. Apply it only to a matching unpatched checkout. The tests use isolated SQLite data.

```sh
patch --dry-run -p1 < "$AMARA_ROOT/backend/studio/catalogue-gallery.patch"
patch -p1 < "$AMARA_ROOT/backend/studio/catalogue-gallery.patch"
php vendor/bin/phpunit --do-not-cache-result "$AMARA_ROOT/backend/studio/tests/StudioGalleryTest.php" tests/Unit/Services/SokoReadRepositoryTest.php tests/Unit/Services/SokoCommerceProjectionTest.php tests/Unit/Services/VerifiedTerminalIdentityTest.php
```

New v9 product artwork binds the gallery, visible details and price to the listing. Existing queued artwork keeps its earlier revision. If a listing changes between preparation and publication, Amara asks for fresh preparation. The 30-second edit accepts up to 24 distinct sources and 48 MiB of normalized images. Oversize galleries require review. The visual pass skips duplicate, unsuitable and low-resolution photographs and holds artwork when it cannot produce a usable composition.
