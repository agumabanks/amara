package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AmaraCreativeDirectorTest {
    private fun item(title: String = "Self-Inking Stamp", description: String = "Blue ink for office paperwork.") =
        SokoListing("207", title, description, 25000, "Office", 1, 0, 2,
            "https://soko24.co/stamp.jpg", JSONObject().put("slug", "stamp").put("whatsapp_number", "0706272481"))
    @Test fun staticDestinationsAndVideoDestinationsReceiveTheRightCreative() {
        val listing = item(); val basic=AmaraAdSpec.from(listing)
        for(c in AmaraCreativeDirector.Channel.entries) {
            val ad=AmaraCreativeDirector.forChannel(basic,listing,c,1)
            if(c in setOf(AmaraCreativeDirector.Channel.WHATSAPP_GROUP, AmaraCreativeDirector.Channel.X_POST)) {
                assertEquals("photo",ad.format);assertEquals("square",ad.aspect);assertNull(ad.motion)
            } else { assertEquals("video",ad.format);assertEquals("portrait",ad.aspect);assertNotNull(ad.motion) }
            assertEquals(basic.price,ad.price);assertEquals(basic.whatsapp,ad.whatsapp);assertEquals(basic.gallery,ad.gallery)
        }
    }
    @Test fun servicesUseLabelledCatalogueImagesWithoutClaimingPortfolioWork() {
        val listing=item("Annual Report Design").apply { raw.put("offering_type", "SERVICE") }
        val ad=AmaraCreativeDirector.forChannel(AmaraAdSpec.from(listing),listing,AmaraCreativeDirector.Channel.REEL,2)
        assertEquals("photo-reveal",ad.motion!!.direction)
        assertTrue(ad.motion.hook.contains("story"));assertEquals("From UGX 25,000",ad.price)
    }
    @Test fun catalogueFactMustBeCompleteShortAndFreeOfFaqOrHype() {
        for(description in listOf("Best stamp guaranteed to change your life.", "FAQs: Is it durable? Yes.", "A ".repeat(90), "")) {
            val listing=item(description=description)
            val ad=AmaraCreativeDirector.forChannel(AmaraAdSpec.from(listing),listing,AmaraCreativeDirector.Channel.REEL,1)
            assertEquals("price",ad.motion!!.detailSource);assertEquals(ad.price,ad.motion.detail)
        }
        val listing=item()
        val ad=AmaraCreativeDirector.forChannel(AmaraAdSpec.from(listing),listing,AmaraCreativeDirector.Channel.REEL,1)
        assertEquals("description",ad.motion!!.detailSource);assertEquals(listing.description,ad.motion.detail)
    }
    @Test fun CampaignVarietySurvivesRestartAndChangesTheImmutableFingerprint() {
        val listing=item()
        val contents=(0..3).map { TikTokProductContent.from(listing,creativeVariant=it,motionVersion=AmaraMotionPlan.POLISHED_VERSION)!! }
        assertEquals(4,contents.map { it.ad.motion!!.direction }.toSet().size)
        assertEquals(4,contents.map { it.fingerprint }.toSet().size)
        for(c in contents) assertEquals(c.ad,AmaraAdSpec.fromJson(c.ad.toJson()))
        assertEquals(contents[2],TikTokProductContent.from(listing,creativeVariant=2,motionVersion=AmaraMotionPlan.POLISHED_VERSION))
        assertNull(TikTokProductContent.from(listing)!!.ad.motion) // An already bound v9 draft keeps its identity.
        val changed=TikTokProductContent.from(listing.copy(priceUgx=30000),creativeVariant=2)!!
        assertNotEquals(contents[2].fingerprint,changed.fingerprint)
    }
    @Test fun corruptedOrUnsupportedBriefCannotBecomeReusableMedia() {
        val listing=item();val ad=AmaraCreativeDirector.forChannel(AmaraAdSpec.from(listing),listing,AmaraCreativeDirector.Channel.REEL,1)
        for((key,value) in listOf("version" to "unknown", "direction" to "unknown", "hook" to "", "detail_source" to "invented")) {
            assertThrows(IllegalArgumentException::class.java) {
                AmaraAdSpec.fromJson(ad.toJson().also { it.getJSONObject("motion").put(key,value) })
            }
        }
    }
    @Test fun topicMatchingDoesNotTurnInkOrPhonesIntoCustomStampOrLogoServices() {
        val listing=item("Stamp Ink Refill")
        val ad=AmaraCreativeDirector.forChannel(AmaraAdSpec.from(listing),listing,AmaraCreativeDirector.Channel.REEL,0)
        assertTrue(ad.motion!!.hook.contains("impressions"));assertFalse(ad.motion.question.contains("wording"))
        val phone=item("Smartphone With Fast Charging")
        val other=AmaraCreativeDirector.forChannel(AmaraAdSpec.from(phone,headline="Smartphone Fast Charging"),phone,AmaraCreativeDirector.Channel.REEL,0)
        assertFalse(other.motion!!.hook.contains("stamp"));assertFalse(other.motion.question.contains("wording"))
    }
    @Test fun fixedWordStampDoesNotPromiseCustomWording() {
        val listing=item("Self-Inking Stamp - ORIGINAL - Blue Ink")
        val content=TikTokProductContent.from(listing,creativeVariant=1)!!
        assertTrue(content.ad.motion!!.hook.contains("ORIGINAL"))
        assertFalse(content.ad.motion.question.contains("wording"))
        assertFalse(content.caption.contains("wording"))
    }
}
