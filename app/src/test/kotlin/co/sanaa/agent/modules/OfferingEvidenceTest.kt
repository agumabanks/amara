package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OfferingEvidenceTest {
    private fun listing(description: String, title: String = "Exhibition Booth Backdrop Printing") =
        SokoListing("service:167", title, description, 400000, "Printing", 1, 0, 2,
            "https://soko24.co/backdrop.png", JSONObject().put("slug", "exhibition-booth-backdrop-printing-uganda")
                .put("offering_type", "SERVICE"))
    @Test fun observedBackdropBoilerplateIsNeitherCaptionNorVideoEvidence() {
        val item=listing("Weak documents cost businesses time, approvals, and opportunities.")
        val content=TikTokProductContent.from(item,headline=if(item.title.startsWith("Brand")) "Brand Identity Development" else "Booth Backdrop Printing",creativeVariant=418058755)!!
        assertEquals("price", content.ad.motion!!.detailSource)
        assertEquals("From 400,000/=", content.ad.motion.detail)
        assertTrue(content.ad.motion.hook.contains("booth"))
        assertTrue(content.ad.motion.question.contains("venue"))
        assertFalse(content.caption.contains("Weak documents"))
        assertTrue(content.caption.contains(content.ad.motion.hook))
        assertFalse(GroupPromotionContent.from(item)!!.caption.contains("Weak documents"))
    }
    @Test fun scanPastBoilerplateToARealAttributeWithoutJoiningOrInventingCopy() {
        val item=listing("Weak documents cost businesses time, approvals, and opportunities. Printed on 440 gsm material. FAQs What size do you need?")
        assertEquals("Printed on 440 gsm material.", OfferingEvidence.fact(item))
        assertEquals("description", TikTokProductContent.from(item,headline=if(item.title.startsWith("Brand")) "Brand Identity Development" else "Booth Backdrop Printing",creativeVariant=0)!!.ad.motion!!.detailSource)
    }
    @Test fun marketingClaimsDoNotBecomeFactsEvenWhenTheyNameAMaterial() {
        for(text in listOf("Cheap cotton gifts boost sales.","Blue ink guaranteed to transform your business.",
            "Your logo is the foundation of your brand.","Do you need 440 gsm material?", "FAQs: Blue ink."))
            assertEquals(text,"",OfferingEvidence.fact(listing(text)))
        assertEquals("Blue fabric, adjustable height.", OfferingEvidence.fact(listing("Blue fabric, adjustable height.", "Office Chair")))
    }
    @Test fun aV1BoundCampaignReconstructsItsOriginalCopyAndSerializedBrief() {
        val item=listing("Weak documents cost businesses time, approvals, and opportunities.")
        val old=TikTokProductContent.from(item,creativeVariant=418058755,motionVersion=AmaraMotionPlan.LEGACY_VERSION)!!
        val stored=AmaraAdSpec.fromJson(old.ad.toJson())
        assertEquals("amara-motion-v1",stored.motion!!.version)
        assertEquals("Which detail matters to you?",stored.motion.hook)
        assertEquals(item.description,stored.motion.detail)
        assertTrue(old.caption.contains(item.description))
        val replay=TikTokProductContent.from(item,headline=stored.headline,creativeVariant=418058755,motionVersion=stored.motion.version)!!
        assertEquals(old.caption,replay.caption);assertEquals(old.fingerprint,replay.fingerprint)
        assertEquals(old.ad.toJson().toString(),stored.toJson().toString())
        val fresh=TikTokProductContent.from(item,headline=if(item.title.startsWith("Brand")) "Brand Identity Development" else "Booth Backdrop Printing",creativeVariant=418058755)!!
        assertNotEquals(old.fingerprint,fresh.fingerprint)
    }
    @Test fun copiedMarketingForAnIdentityServiceFallsBackToPriceAndItsOwnTopic() {
        val item=listing("Bad signage hides your business, weakens trust, and wastes good locations.","Brand Style Guide & Identity Development")
        val content=TikTokProductContent.from(item,headline=if(item.title.startsWith("Brand")) "Brand Identity Development" else "Booth Backdrop Printing",creativeVariant=1)!!
        assertTrue(content.ad.motion!!.hook.contains("identity"))
        assertFalse(content.caption.contains("signage"));assertEquals("price",content.ad.motion.detailSource)
    }
    @Test fun aV2BoundCampaignKeepsEvidenceCopyAfterTheVisualUpgrade() {
        val item=listing("Weak documents cost businesses time, approvals, and opportunities.")
        val old=TikTokProductContent.from(item,creativeVariant=1,motionVersion=AmaraMotionPlan.PREVIOUS_VERSION)!!
        assertEquals("amara-motion-v2",old.ad.motion!!.version)
        assertFalse(old.caption.contains(item.description))
        assertTrue(old.caption.contains(old.ad.motion.hook))
        val stored=AmaraAdSpec.fromJson(old.ad.toJson())
        val replay=TikTokProductContent.from(item,headline=stored.headline,creativeVariant=1,motionVersion=stored.motion!!.version)!!
        assertEquals(old.fingerprint,replay.fingerprint)
        assertEquals(old.caption,replay.caption)
        val fresh=TikTokProductContent.from(item,headline=if(item.title.startsWith("Brand")) "Brand Identity Development" else "Booth Backdrop Printing",creativeVariant=1)!!
        assertNotEquals(old.caption,fresh.caption)
        assertEquals("From UGX 400,000",old.ad.motion!!.detail)
        assertEquals("From 400,000/=",fresh.ad.motion!!.detail)
        assertNotEquals(old.fingerprint,fresh.fingerprint)
    }
}
