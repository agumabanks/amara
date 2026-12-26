package co.sanaa.agent.core.growth

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GrowthStoreAudienceTest {
    @Test fun failedPhotosRemainLocalToEachPublicationAudienceAndDoNotCreateUncertainDeliveries() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("amara_growth.db")
        val listing = SokoListing("bad", "Office chair", "", 120000, "Furniture", 1, 0, 2,
            "https://example.com/chair.jpg", JSONObject().put("slug", "chair"))
        val audiences = listOf("youtube:708:128", "wa-status:708:128", GrowthStore.groupAudience("708:128", "synthetic-group"))
        audiences.forEachIndexed { index, audience ->
            GrowthStore(context).use { it.recordMediaRejection("synthetic-$index", audience, listing) }
        }
        GrowthStore(context).use { store ->
            for (audience in audiences) {
                assertEquals("good", store.selectForAudience(listOf(listing, listing.copy(id = "good")), audience)?.id)
                assertTrue(store.verifiedHistory(audience).isEmpty())
                assertTrue(store.unresolvedListingIds(audience).isEmpty())
                assertEquals("bad", store.selectForAudience(listOf(listing.copy(imageUrl = "https://example.com/repaired.jpg")), audience)?.id)
            }
            assertEquals("bad", store.selectForAudience(listOf(listing), "youtube:254:24")?.id)
        }
    }

    @Test fun verifiedCoverageAndUncertainHoldsSurviveRestartWithoutCrossingAudiences() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("amara_growth.db")
        val audience = GrowthStore.groupAudience("708:128", "group-a")
        val template = SokoListing("base", "Office chair", "Blue fabric", 120000, "Furniture",
            1, 0, 2, "https://soko24.co/uploads/chair.jpg", JSONObject().put("slug", "office-chair-1"))
        GrowthStore(context).use { store ->
            listOf("PREPARED", "FAILED", "HEADLINE_REJECTED", "UNCERTAIN", "VERIFIED").forEach { outcome ->
                store.bind(outcome, audience, template.copy(id = outcome))
                store.outcome(outcome, outcome)
            }
        }
        GrowthStore(context).use { store ->
            assertEquals(listOf("VERIFIED"), store.verifiedHistory(audience).map { it.listingId })
            assertEquals(setOf("UNCERTAIN"), store.unresolvedListingIds(audience))
            assertTrue(store.verifiedHistory("other-shop").isEmpty())
            assertTrue(store.unresolvedListingIds(GrowthStore.groupAudience("708:128", "group-b")).isEmpty())
            val offerings = listOf("UNCERTAIN", "VERIFIED", "FAILED", "fresh").map { template.copy(id = it) }
            assertEquals("fresh", store.selectForAudience(offerings, audience) { 0 }?.id)
            assertEquals("FAILED", store.selectForAudience(offerings.dropLast(1), audience) { 0 }?.id)
            assertTrue(store.selectForAudience(listOf(template.copy(id = "UNCERTAIN")), audience) == null)
            store.outcome("UNCERTAIN", "VERIFIED")
            assertTrue(store.unresolvedListingIds(audience).isEmpty())
            assertEquals(setOf("UNCERTAIN", "VERIFIED"), store.verifiedHistory(audience).map { it.listingId }.toSet())
        }
    }

    @Test fun groupRotationHistoryDoesNotCrossShopOrGroup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("amara_growth.db")
        val listing = SokoListing("chair-1", "Office chair", "Blue fabric", 120000, "Furniture",
            1, 0, 2, "https://soko24.co/uploads/chair.jpg", JSONObject().put("slug", "office-chair-1"))
        GrowthStore(context).use { store ->
            val first = GrowthStore.groupAudience("708:128", "group-a")
            store.bind("promotion-1", first, listing)
            store.outcome("promotion-1", "VERIFIED")
            assertEquals(listOf("chair-1"), store.history(first).map { it.listingId })
            assertTrue(store.history(GrowthStore.groupAudience("254:24", "group-a")).isEmpty())
            assertTrue(store.history(GrowthStore.groupAudience("708:128", "group-b")).isEmpty())
            assertTrue(store.history("Sales team").isEmpty())
            repeat(250) { index ->
                store.bind("large-$index", first, listing.copy(id="catalogue-$index"))
            }
            assertEquals(251,store.history(first).size)
            store.bind("repeat-chair",first,listing)
            assertEquals(251,store.history(first).size)
        }
    }
    @Test fun newCadenceAndFallbackCannotRecycleRecentlyVerifiedTikTokProduct() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("amara_growth.db")
        val listing = SokoListing("same", "Office chair", "Blue fabric", 120000, "Furniture",
            1, 0, 2, "https://soko24.co/uploads/chair.jpg", JSONObject().put("slug", "chair"))
        GrowthStore(context).use { store ->
            store.bind("old-cadence", "tiktok:328:41", listing)
            store.outcome("old-cadence", "VERIFIED")
        }
        GrowthStore(context).use { store ->
            assertTrue(store.selectForAudience(listOf(listing), "tiktok:328:41") == null)
            assertEquals("other", store.selectForAudience(listOf(listing, listing.copy(id="other")), "tiktok:328:41")?.id)
            assertEquals("same", store.selectForAudience(listOf(listing), "tiktok:708:128")?.id)
            assertEquals("same", store.selectForAudience(listOf(listing), "youtube:328:41")?.id)
            store.writableDatabase.execSQL("UPDATE promotions SET created_at=? WHERE work_key=?",
                arrayOf<Any>(System.currentTimeMillis()-7*60*60*1000L,"old-cadence"))
            assertEquals("same", store.selectForAudience(listOf(listing), "tiktok:328:41")?.id)
        }
    }

    @Test fun rejectedPhotosRotateToUntouchedOfferingsAfterRestartWithoutCreatingDeliveryOrUploadHolds() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("amara_growth.db")
        val bad = SokoListing("bad", "Office chair", "", 120000, "Furniture",
            1, 0, 2, "https://soko24.co/uploads/chair.jpg", JSONObject().put("slug", "chair"))
        val good = bad.copy(id = "good")
        val audience = "tiktok:708:128"
        GrowthStore(context).use { it.recordMediaRejection("cadence-1", audience, bad) }
        GrowthStore(context).use { store ->
            assertEquals("good", store.selectForAudience(listOf(bad, good), audience) { 0 }?.id)
            assertTrue(store.verifiedHistory(audience).isEmpty())
            assertTrue(store.unresolvedListingIds(audience).isEmpty())
            assertTrue(store.recentTikTokListingIds(audience).isEmpty())
            assertTrue(store.history("tiktok:328:41").isEmpty())
            // A repaired item remains eligible; failure is not a permanent blacklist.
            assertEquals("bad", store.selectForAudience(listOf(bad.copy(imageUrl="https://soko24.co/uploads/repaired.jpg")), audience) { 0 }?.id)
        }
    }

    @Test fun previouslyVerifiedPhotoFailureDoesNotMonopolizeFallbackAndRepairedMediaRemainsEligible() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("amara_growth.db")
        val bad=SokoListing("bad", "Office chair", "", 120000, "Furniture",1,0,2,
            "https://soko24.co/uploads/old.jpg",JSONObject().put("slug","chair").put("gallery_urls",org.json.JSONArray().put("https://soko24.co/uploads/side.jpg")))
        val good=bad.copy(id="good")
        val audience="tiktok:708:128"
        GrowthStore(context).use { store ->
            for(row in listOf(bad,good)) { store.bind("old-"+row.id,audience,row);store.outcome("old-"+row.id,"VERIFIED") }
            store.writableDatabase.execSQL("UPDATE promotions SET created_at=?",arrayOf<Any>(System.currentTimeMillis()-7*60*60_000L))
            store.recordMediaRejection("new-cadence",audience,bad)
        }
        GrowthStore(context).use { store ->
            assertEquals("good",store.selectForAudience(listOf(bad,good),audience){0}?.id)
            assertNull(store.selectForAudience(listOf(bad),audience))
            assertEquals("bad",store.selectForAudience(listOf(bad.copy(imageUrl="https://soko24.co/uploads/repaired.jpg")),audience)?.id)
            assertEquals("bad",store.selectForAudience(listOf(bad),"tiktok:328:41")?.id)
            assertEquals(setOf("bad","good"),store.verifiedHistory(audience).map { it.listingId }.toSet())
            assertTrue(store.unresolvedListingIds(audience).isEmpty())
            store.writableDatabase.execSQL("UPDATE promotions SET created_at=? WHERE outcome='MEDIA_REJECTED'",arrayOf<Any>(System.currentTimeMillis()-61*60_000L))
            assertEquals("bad",store.selectForAudience(listOf(bad),audience)?.id)
        }
    }


    @Test fun rejectedLayoutRotatesWithoutPoisoningTheListingOrCaseSensitiveRepairs() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("amara_growth.db")
        val item=SokoListing("chair","Office chair","",120000,"Furniture",1,0,2,
            "https://example.com/chair.jpg?sig=Ab",JSONObject().put("slug","chair"))
        val audience="tiktok:708:128"
        GrowthStore(context).use { store ->
            store.recordLayoutRejection("one",audience,item)
            assertEquals("other",store.selectForAudience(listOf(item,item.copy(id="other")),audience){0}?.id)
            assertEquals("chair",store.selectForAudience(listOf(item),audience){0}?.id)
            store.recordMediaRejection("two",audience,item)
            assertNull(store.selectForAudience(listOf(item),audience){0})
            val repaired=item.copy(imageUrl="https://example.com/chair.jpg?sig=ab")
            assertEquals("chair",store.selectForAudience(listOf(repaired),audience){0}?.id)
            assertTrue(store.verifiedHistory(audience).isEmpty())
            assertTrue(store.unresolvedListingIds(audience).isEmpty())
        }
    }
}
