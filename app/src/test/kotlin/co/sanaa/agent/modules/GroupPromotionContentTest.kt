package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GroupPromotionContentTest {
    private fun item(service: Boolean = false) = SokoListing("7", "Office chair", "<p>Blue fabric, adjustable height.</p>", 120000, "Furniture", 1, 0, 2,
        "https://soko24.co/uploads/chair.jpg", JSONObject().put("slug", "office-chair").put("offering_type", if (service) "SERVICE" else "PRODUCT"))
    @Test fun photoAndRichFactsRemainBoundToTheSameOffering() {
        val post = GroupPromotionContent.from(item())!!
        assertEquals(item().imageUrl, post.imageUrl)
        assertTrue(post.caption.contains("Blue fabric, adjustable height."))
        assertTrue(post.caption.startsWith("Make room for a better workday.\n\nOffice chair — UGX 120,000"))
        assertTrue(post.caption.contains("https://soko24.co/product/office-chair"))
        assertFalse(post.caption.contains("<p>"))
        assertTrue(post.caption.contains("confirm availability"))
        assertFalse(post.caption.contains("Choosing a chair"))
        assertFalse(post.caption.contains("desk height"))
        assertFalse(post.caption.contains("#"))
    }
    @Test fun serviceCaptionAsksForScopeAndPreservesServiceRoute() {
        val post = GroupPromotionContent.from(item(true))!!
        assertTrue(post.caption.contains("/service/"))
        assertTrue(post.caption.contains("your brief"))
        assertFalse(post.caption.contains("confirm availability and delivery"))
    }
    @Test fun detailIsOptInAndVariantsStayBoundToTheOffer() {
        val listing = item().copy(description = "Adjustable height. " + "Blue fabric with a padded seat. ".repeat(12))
        val brief = GroupPromotionContent.from(listing)!!
        val detail = GroupPromotionContent.from(listing, detailed = true)!!
        assertTrue(detail.caption.length > brief.caption.length)
        assertFalse(brief.caption.contains("padded seat"))
        assertNotEquals(brief.caption, GroupPromotionContent.from(listing, variant = 1)!!.caption)
        assertEquals(brief.imageUrl, detail.imageUrl)
    }
    @Test fun captionDoesNotRequireArtworkHeadlineBeforePlannerRuns() {
        val listing = item().copy(title = "Acme Premium Solid Oak Dining Table")
        val post = GroupPromotionContent.from(listing)!!
        assertTrue(post.caption.contains(listing.title))
        assertEquals(listing.imageUrl, post.imageUrl)
        assertTrue(post.caption.contains("/product/office-chair"))
    }
    @Test fun missingMediaNeverCreatesTextOnlyPromotion() {
        assertNull(GroupPromotionContent.from(item().copy(imageUrl = null)))
    }
    @Test fun longHtmlDescriptionKeepsPriceAndLinkReadable() {
        val post=GroupPromotionContent.from(item().copy(description="<p>Customer&#039;s &quot;chair&quot; " + "adjustable comfort ".repeat(80) + "</p>"))!!
        assertFalse(post.caption.contains("Customer's \"chair\""))
        assertFalse(post.caption.contains("&#039;"))
        assertTrue(post.caption.length < 500)
        assertTrue(post.caption.contains("120,000"))
        assertTrue(post.caption.contains("/product/office-chair"))
    }
    @Test fun deliveredCataloguePitchDoesNotBecomeClippedSalesCopy() {
        val listing=item().copy(title="LED Neon Signs", description="Picture this: someone walking past your shop in Wandegeya and seeing a bright sign that transforms your business.")
        val post=GroupPromotionContent.from(listing)!!
        assertFalse(post.caption.contains("Picture this"))
        assertFalse(post.caption.contains("…"))
        assertTrue(post.caption.startsWith("Give them a reason to stop and look."))
        assertTrue(post.caption.contains("LED Neon Signs — UGX 120,000"))
        assertTrue(post.caption.contains("/product/office-chair"))
    }
    @Test fun repeatedTitleIsRemovedButACompleteCatalogueFactIsKept() {
        val post=GroupPromotionContent.from(item().copy(description="Office chair. Adjustable height."))!!
        assertEquals(1, Regex("Office chair").findAll(post.caption).count())
        assertTrue(post.caption, post.caption.contains("Adjustable height."))
    }
    @Test fun nativeAnnualReportFaqCaptionIsRemovedWithoutLosingTheBoundOffer() {
        val listing=item(true).copy(title="Annual Report Design",priceUgx=800000,
            description="<h2>FAQs</h2><p>Do you help with sizing before production?</p><p>Yes, contact us.</p>",
            raw=JSONObject().put("slug","annual-report-design-uganda").put("offering_type","SERVICE"))
        for(detailed in listOf(false,true)) {
            val ad=GroupPromotionContent.from(listing,detailed)!!
            assertFalse(ad.caption.contains("FAQs"));assertFalse(ad.caption.contains("sizing"));assertFalse(ad.caption.contains("Yes, contact"))
            assertTrue(ad.caption.startsWith("Your year's work deserves a story."))
            assertTrue(ad.caption.contains("Annual Report Design — From UGX 800,000"))
            assertTrue(ad.caption.contains("/service/annual-report-design-uganda"));assertEquals(listing.imageUrl,ad.imageUrl)
        }
    }
    @Test fun realShortDescriptionSurvivesButTheFaqAndQuestionDoNot() {
        val ad=GroupPromotionContent.from(item().copy(description="Do you need a chair? Blue fabric. FAQs Do you deliver?"))!!
        assertTrue(ad.caption.contains("Blue fabric."));assertFalse(ad.caption.contains("Do you"));assertFalse(ad.caption.contains("FAQs"))
    }
}
