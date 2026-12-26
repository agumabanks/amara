package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokProductContentTest {
    @Test fun catalogueEligibilityMatchesContentValidation() {
        val candidates = listOf(listing(), listing().copy(title=" "), listing().copy(id=""),
            listing().copy(imageUrl=null), listing().copy(imageUrl="https://user:secret@soko24.co/image"),
            listing().copy(imageUrl="file:///private/photo"), listing().copy(title="x".repeat(301))) +
            listOf("", "null", "../other", "valid-slug").map { slug ->
                listing().copy(raw=JSONObject().put("slug",slug))
            }
        candidates.forEach { assertEquals(TikTokProductContent.from(it) != null, TikTokProductContent.isEligible(it)) }
    }
    @Test fun persistedHeadlineKeepsStoryAndFeedFingerprintIdentical() {
        val item = listing().copy(title = "Acme Premium Solid Oak Dining Table")
        assertTrue(TikTokProductContent.isEligible(item))
        val feed = TikTokProductContent.from(item, headline = "Dining Table")!!
        val saved = AmaraAdSpec.fromJson(feed.ad.toJson())
        val story = TikTokProductContent.from(item, headline = saved.headline)!!
        assertEquals(feed.fingerprint, story.fingerprint)
        assertEquals("Dining Table", story.ad.headline)
    }
    @Test fun publicShopAddressAddsLocationTagsAndChangesContentBinding() {
        val original = TikTokProductContent.from(listing())!!
        val located = listing().copy(raw = JSONObject().put("slug", "office-chair-7").put("shop_address", "Nasser road Kampala"))
        val content = TikTokProductContent.from(located)!!
        assertTrue(content.caption.endsWith("#soko24 #OfficeChair #SanaaMedia #NasserRoad #Kampala"))
        assertNotEquals(original.fingerprint, content.fingerprint)
        val service = located.copy(raw = JSONObject(located.raw.toString()).put("offering_type", "SERVICE"))
        assertTrue(TikTokProductContent.from(service)!!.caption.endsWith("#NasserRoad #Kampala"))
    }

    @Test fun studioStoryRechecksCatalogueBeforeReusingTheVerifiedFeedCreative() {
        val base = TikTokProductContent.from(listing(), creativeVariant = 42)!!
        val studioAd = AdStudioPolicy.apply(base.ad, listing(), "tiktok", "1:2", 1,
            AdStudioPolicy.defaults("tiktok"), "poster")
        val feed = base.withStudio(studioAd, AdStudioPolicy.caption(studioAd, listing(), "tiktok"))
        val payload = JSONObject().put("ad", feed.ad.toJson()).put("caption", feed.caption)
            .put("product_fingerprint", feed.fingerprint)
        assertNotEquals(base.fingerprint, feed.fingerprint)
        fun restore(row: SokoListing, bound: JSONObject): TikTokProductContent? {
            val saved = bound.getJSONObject("ad")
            return TikTokProductContent.from(row, headline = saved.getString("headline"), creativeVariant = 42,
                motionVersion = saved.getJSONObject("motion").getString("version"))!!.matchingBound(bound)
        }
        val restored = restore(listing(), payload)!!
        assertEquals(feed.fingerprint, restored.fingerprint)
        assertEquals(feed.caption, restored.caption)
        assertEquals(feed.ad.toJson().toString(), restored.ad.toJson().toString())
        for (changed in listOf(listing().copy(priceUgx = 42), listing().copy(title = "Different item"),
            listing().copy(description = "Changed fabric"), listing().copy(imageUrl = "https://soko24.co/other.jpg"))) {
            assertNull(restore(changed, payload))
        }
        assertNull(base.matchingBound(JSONObject(payload.toString()).put("caption", "Different offer")))
        val alteredAd = JSONObject(payload.toString()).also { it.getJSONObject("ad").put("headline", "Different offering") }
        assertNull(base.matchingBound(alteredAd))
        assertNull(base.matchingBound(JSONObject(payload.toString()).put("caption", "")))
    }

    @Test fun legacyStoryBindingStillRejectsChangedCatalogueContent() {
        val base = TikTokProductContent.from(listing())!!
        val payload = JSONObject().put("product_fingerprint", base.fingerprint)
        assertEquals(base, base.matchingBound(payload))
        assertNull(TikTokProductContent.from(listing().copy(priceUgx = 42))!!.matchingBound(payload))
    }

    private fun listing() = SokoListing("7", "Office chair", "Blue fabric", 120000, "Furniture", 1, 0, 2,
        "https://soko24.co/uploads/chair.jpg", JSONObject().put("slug", "office-chair-7"))

    @Test fun sameProductSuppliesPhotoTitlePriceAndShoppingLink() {
        val content = TikTokProductContent.from(listing())!!
        assertEquals(listing().imageUrl, content.imageUrl)
        assertEquals("https://soko24.co/product/office-chair-7", content.shoppingUrl)
        assertTrue(content.caption.contains("Office chair — 120,000/="))
        assertTrue(content.caption.contains("Blue fabric"))
        assertTrue(content.caption.contains("desk"))
        assertFalse(content.caption.contains("Take a closer look"))
    }

    @Test fun missingOrUnsafeMediaAndSlugsFailClosed() {
        assertNull(TikTokProductContent.from(listing().copy(imageUrl = null)))
        assertNull(TikTokProductContent.from(listing().copy(imageUrl = "file:///private/photo")))
        for (slug in listOf("", "null", "../another", "chair?redirect=other", "chair/other")) {
            assertNull(TikTokProductContent.from(listing().copy(raw = JSONObject().put("slug", slug))))
        }
    }

    @Test fun anyChangedProductContentInvalidatesRetryBinding() {
        val original = TikTokProductContent.from(listing())!!.fingerprint
        for (changed in listOf(listing().copy(title = "Office Desk"), listing().copy(description = "Red fabric"),
            listing().copy(imageUrl = "https://soko24.co/uploads/desk.jpg"), listing().copy(priceUgx = 42),
            listing().copy(raw = JSONObject().put("slug", "another-product")))) {
            assertNotEquals(original, TikTokProductContent.from(changed)!!.fingerprint)
        }
        assertEquals(original, TikTokProductContent.from(listing())!!.fingerprint)
    }

    @Test fun servicesUseTheirOwnBookingRoute() {
        val service = listing().copy(id = "service:7", raw = JSONObject().put("slug", "design").put("offering_type", "SERVICE"))
        val content = TikTokProductContent.from(service)!!
        assertEquals("https://soko24.co/service/design", content.shoppingUrl)
        assertTrue(content.caption.contains("Book: "))
    }

    @Test fun blankTitleDoesNotPublishGenericAdvertisement() {
        assertNull(TikTokProductContent.from(listing().copy(title = " ")))
    }
    @Test fun publicWhatsAppSurvivesVideoSpecSerializationAndChangesCreativeIdentity() {
        val video = listing().copy(raw = JSONObject(listing().raw.toString())
            .put("gallery_urls", org.json.JSONArray(listOf(listing().imageUrl, "https://soko24.co/detail.jpg"))))
        val without = TikTokProductContent.from(video)!!
        val withContact = TikTokProductContent.from(video, "+256706272481")!!
        assertEquals("video", withContact.ad.format)
        assertEquals("+256706272481", AmaraAdSpec.fromJson(withContact.ad.toJson()).whatsapp)
        assertTrue(withContact.caption.contains("WhatsApp: +256706272481"))
        assertNotEquals(without.fingerprint, withContact.fingerprint)
        assertEquals(withContact.fingerprint, TikTokProductContent.from(video, "+256706272481")!!.fingerprint)
    }

    @Test fun productTemplateCanDisplayFullTitleWithoutLosingTheOriginalHeadline() {
        val item = listing().copy(title = "Acme Solid Oak Dining Table")
        val headline = "Dining Table"
        val base = TikTokProductContent.from(item, headline = headline, creativeVariant = 42)!!
        val artwork = AdStudioPolicy.apply(base.ad, item, "tiktok", "1:2", 1,
            AdStudioPolicy.defaults("tiktok").put("templates", org.json.JSONArray().put("orbit-glass")), "orbit-glass")
        assertEquals(item.title, artwork.headline)
        val feed = base.withStudio(artwork, AdStudioPolicy.caption(artwork, item, "tiktok"))
        val payload = JSONObject().put("ad", feed.ad.toJson()).put("caption", feed.caption)
            .put("product_fingerprint", feed.fingerprint)
        assertEquals(item.title, TikTokProductContent.sourceHeadline(payload))
        payload.put("catalogue_headline", headline)
        fun restore(row: SokoListing) = TikTokProductContent.from(row,
            headline = TikTokProductContent.sourceHeadline(payload), creativeVariant = 42)!!.matchingBound(payload)
        assertEquals(feed.fingerprint, restore(item)?.fingerprint)
        assertNull(restore(item.copy(priceUgx = 42)))
        assertNull(restore(item.copy(description = "Changed")))
    }
}
