package co.sanaa.agent.actions

import android.graphics.*
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.modules.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BuyerStoryTest {
    private val url = "https://example.test/cover.jpg"
    private val title = "Campus Men's Artemis Running Shoes"
    private fun item(name: String = title) = SokoListing("7", name, "100 pages", 150000, "", 2, 0, 3, url,
        JSONObject().put("gallery_urls", JSONArray().put("https://example.test/unreviewed.jpg"))
            .put("shop_name", "Example Store").put("offering_type", if ("Receipt" in name) "SERVICE" else "PRODUCT"))
    private fun base(row: SokoListing) = AmaraCreativeDirector.forChannel(
        AmaraAdSpec.from(row, "+256700000000", artworkTemplate = "editorial"), row,
        AmaraCreativeDirector.Channel.TIKTOK, 0)
    private fun fresh(row: SokoListing, ad: AmaraAdSpec = base(row)) =
        AdStudioPolicy.finishArtwork(BuyerStory.bind(ad, row, "tiktok", "1:2"), "tiktok")

    @Before fun initFonts() = SanaaFonts.initialize(ApplicationProvider.getApplicationContext())

    @Test fun rotationAndCaptionUseTheSameOpeningForEveryOriginalTemplate() {
        for (row in listOf(item(), item("Custom A5 Receipt Book"), item("Apple iPhone 12 Pro Max 5G — UK Used"))) {
            val openings = AdStudioPolicy.portraitTemplates.map { template ->
                val ad = fresh(row, base(row).copy(template = template))
                val story = requireNotNull(BuyerStory.bound(ad))
                assertEquals(story.opening(template), ad.motion!!.hook)
                assertEquals(story.opening(template), AdStudioPolicy.caption(ad, row, "tiktok").lineSequence().first())
                story.opening(template)
            }
            assertEquals(5, openings.distinct().size)
        }
    }

    @Test fun physicalProbeCoversTheThreeDesignsAndFourPlacements() {
        val checks = BuyerStoryReview.render()
        assertEquals(24, checks.length())
        for (i in 0 until checks.length()) {
            val check = checks.getJSONObject(i)
            assertEquals(900, check.getInt("weight"))
            assertEquals(if (check.getString("channel") == "groups") 1 else 3, check.getInt("frames"))
        }
    }

    @Test fun newBriefSurvivesPersistenceAndUsesOnlyTheBoundCover() {
        val row = item()
        val previous = AdStudioPolicy.finishArtwork(base(row), "tiktok")
        val saved = previous.toJson().toString()
        val ad = AmaraAdSpec.fromJson(fresh(row, previous).toJson())
        assertEquals(saved, previous.toJson().toString())
        assertNull(BuyerStory.bound(AmaraAdSpec.fromJson(JSONObject(saved))))
        assertEquals(15, AmaraMotionScene.durationSeconds(previous))
        assertEquals(BuyerStory.FOOTWEAR, BuyerStory.bound(ad))
        assertEquals(9, AmaraMotionScene.durationSeconds(ad))
        assertEquals(listOf(0f, 3f, 6f), AdStudioPreview.times(ad))
        assertEquals(listOf(url), ad.gallery)
        assertFalse(CataloguePhotoPlan("https://example.test/swapped.jpg", ad).aligned)
        assertTrue(AdStudioPolicy.caption(ad, row, "tiktok").contains("ARTEMIS"))
        assertEquals("7", ad.studio!!.getString("product_listing_id"))
    }

    @Test fun aSecondAngleRequiresTheExactReviewedSet() {
        val row = item()
        val reviewed = listOf("VsOX0u1ug0DRLMnJB0YuUheHZ441b0LUcvmlzjPb.jpg",
            "3R9r3kSkm9kBEayXTx0jAo6PEF90dXwii0gs2hCS.jpg",
            "baF6zvHQyiFucuapExfUrEO8tDHRioABb0YmCEGg.jpg").map { "https://example.test/$it" }
        val listing = row.copy(imageUrl = reviewed[0])
        val ad = fresh(listing, base(listing).copy(gallery = reviewed))
        assertEquals(reviewed, ad.gallery)
        assertTrue(ad.gallery.all { SanaaPhotoEvidence.sourceHash(ad, it)?.length == 64 })
        val partial = fresh(listing, base(listing).copy(gallery = reviewed.take(2)))
        assertEquals(reviewed.take(1), partial.gallery)
    }

    @Test fun doNotTreatAccessoriesOrANewHandsetAsAUsedPhone() {
        for (name in listOf("Shoe laces", "Apple iPhone 12 Pro Max 5G", "UK Used iPhone 13 case",
                "Shoe polish", "Used Samsung Galaxy Tab", "Shoe rack", "Kitchen cooker")) {
            assertNull(name, BuyerStory.bound(fresh(item(name))))
        }
    }

    @Test fun disputedPackIsNotPromisedAndFullSourceIsRetained() {
        val name = "Custom Cash Sale Receipt Book Printing A5 (400 Pages 200 top 200 bottom)"
        val row = item(name)
        val ad = fresh(row)
        assertEquals(name, ad.catalogueTitle)
        val caption = AdStudioPolicy.caption(ad, row, "tiktok")
        assertTrue(caption.contains("A5") && caption.contains("quantity") && caption.contains("deadline"))
        assertFalse(caption.contains("400") || caption.contains("100 pages"))
        assertTrue(caption.contains("From 150,000/="))
    }

    @Test fun hiddenFieldsAndSpecialCampaignsKeepTheirRules() {
        val row = item()
        val options = AdStudioPolicy.defaults("tiktok").put("showPhone", false).put("showPrice", false)
        val art = AdStudioPolicy.apply(base(row), row, "tiktok", "1:2", 1, options, "poster")
        val ad = fresh(row, art)
        val caption = AdStudioPolicy.caption(ad, row, "tiktok")
        assertFalse(caption.contains("150,000") || caption.contains("WhatsApp"))
        assertNull(ad.whatsapp)
        assertEquals("", ad.price)
        val noHook = art.copy(studio = JSONObject().put("showHook", false))
        assertNull(BuyerStory.bound(fresh(row, noHook)))
        assertNull(BuyerStory.bound(BuyerStory.bind(art.copy(studio = JSONObject().put(SeasonalDeal.KEY, JSONObject())), row, "tiktok", "1:2")))
        assertNull(BuyerStory.bound(fresh(row, art.copy(template = ProductAdTemplate.KINETIC.id))))
    }

    @Test fun previewAndExportKeepTheSellerAndPriceAllTheWayThroughTheReply() {
        val bytes = AdStudioPreview.samplePhoto()
        for (name in listOf(title, "Apple iPhone 12 Pro Max 5G — UK Used", "A5 Receipt Book Printing")) {
            val ad = fresh(item(name))
            val previews = AdStudioPreview.frames(ad, listOf(bytes), detailed = true)
            assertEquals(3, previews.size)
            val frames = previews.map { BitmapFactory.decodeByteArray(it, 0, it.size) }
            val poster = AmaraAdRenderer.render(bytes, ad)
            val output = BitmapFactory.decodeByteArray(poster, 0, poster.size)
            try {
                assertEquals(1080, output.width)
                assertEquals(1920, output.height)
                val first = frames.first()
                for (other in frames.drop(1)) {
                    assertFalse(first.sameAs(other))
                    for (y in listOf(120, 721, 791, 890, 910))
                        for (x in 45..585 step 5) assertEquals(first.getPixel(x,y), other.getPixel(x,y))
                }
            } finally { frames.forEach(Bitmap::recycle); output.recycle() }
        }
    }
}
