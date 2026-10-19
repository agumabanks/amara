package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OfferingGarmentVariantsTest {
    private fun captured()=AmaraAdSpec.fromJson(JSONObject(javaClass.getResourceAsStream("/artwork/v7-waist-apron-native.json")!!.bufferedReader().use{it.readText()}))
    private fun row(title:String=captured().headline,image:Boolean=true)=SokoListing("service:120",title,"",28000,"Uniforms",1,0,1,
        if(image)captured().gallery.single() else null,
        JSONObject().put("slug","branded-basic-waist-apron-logo-uganda").put("offering_type","SERVICE").put("whatsapp_number","+256706272481"))
    @Test fun ActualBrandedBasicWaistApronGetsSpecificCopyAndShortVerbatimTitle() {
        val r=row();val ad=AmaraCreativeDirector.forChannel(AmaraAdSpec.from(r,historicalReplay=true),r,AmaraCreativeDirector.Channel.TIKTOK,-480865344)
        assertEquals(AmaraMotionPlan.CONVERSION_VERSION,ad.motion!!.version)
        assertEquals("photo-reveal",ad.motion!!.direction)
        assertEquals("Make your team recognisable.",ad.motion!!.hook)
        assertEquals("Share sizes, quantity and your logo.",ad.motion!!.question)
        assertEquals("Branded Basic Waist Apron",OfferingVisualEvidence.displayTitle(ad.headline))
        assertEquals(r.title,ad.headline);assertEquals("From UGX 28,000",ad.price)
        assertEquals(captured().gallery,ad.gallery);assertEquals("+256706272481",ad.whatsapp)
        assertTrue(TikTokProductContent.from(r,headline="Branded Waist Apron",creativeVariant=-480865344)!!.caption.contains(r.title))
    }
    @Test fun CapturedV7ApronReplaysExactlyAndKeepsItsOriginalFullTitleAndDirection() {
        val r=row();val old=captured()
        val replay=AmaraCreativeDirector.forChannel(AmaraAdSpec.from(r,historicalReplay=true).copy(template=old.template,background=old.background),r,
            AmaraCreativeDirector.Channel.TIKTOK,-480865344,AmaraMotionPlan.OFFERING_VERSION)
        assertEquals(old,replay)
        assertEquals(old.headline,OfferingVisualEvidence.displayTitle(old.headline,AmaraMotionPlan.OFFERING_VERSION))
        assertEquals(old,AmaraAdSpec.fromJson(old.toJson()))
    }
    @Test fun PlainApronsDoNotInventLogoScopeAndAbstractOrMissingPhotosStayWordsOnly() {
        for(title in listOf("Basic Waist Apron","Bib Aprons","Branded Bib Aprons with Logo")) {
            assertTrue(OfferingVisualEvidence.isGarment(title))
            val r=row(title);val a=AmaraCreativeDirector.forChannel(AmaraAdSpec.from(r,historicalReplay=true),r,AmaraCreativeDirector.Channel.STATUS,0)
            assertEquals("photo-reveal",a.motion!!.direction)
            if(!title.contains("Logo"))assertEquals("Share sizes and quantity.",a.motion!!.question)
        }
        for(title in listOf("Waist Apron Design Consultation","Logo Design for Waist Aprons","Printing Services","Software for Apron Orders")) {
            assertFalse(OfferingVisualEvidence.isGarment(title))
            val r=row(title);assertEquals("kinetic",OfferingVisualEvidence.choose(AmaraAdSpec.from(r,historicalReplay=true),r).direction)
        }
        val r=row(image=false);assertEquals("kinetic",OfferingVisualEvidence.choose(AmaraAdSpec.from(r,historicalReplay=true),r).direction)
    }
}
