package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AdStudioPolicyTest {
    @Test fun hidingTheAttentionOpeningKeepsTheActualProductNameInSanaaArtwork() {
        for(template in AdTemplateRegistry.sanaa.map { it.id }) {
            val ad=AmaraAdSpec("Blue doctors kit","80,000/=",null,"Example Shop",template=template,
                catalogueTitle="Blue doctors kit",gallery=listOf("https://example.test/kit-${SanaaPhotoEvidence.DOCTOR_FRONT}.jpg"),
                studio=JSONObject().put("showHook",false))
            assertEquals("Blue doctors kit",SanaaPhotoEvidence.campaignHeadline(AmaraAdSpec.fromJson(ad.toJson())))
            assertNotEquals("Blue doctors kit",SanaaPhotoEvidence.campaignHeadline(ad.copy(studio=JSONObject().put("showHook",true))))
        }
    }

    @Test fun productTypographyRetainsItsPhotoWhileServiceTypographyUsesWords() {
        for(channel in listOf("status", "tiktok", "youtube")) for(service in listOf(false, true)) {
            val item=listing().copy(raw=JSONObject(listing().raw.toString()).put("offering_type",if(service)"SERVICE" else "PRODUCT"))
            val base=AmaraCreativeDirector.forChannel(AmaraAdSpec.from(item),item,AmaraCreativeDirector.Channel.STATUS,0)
            val prepared=AdStudioPolicy.finishArtwork(AdStudioPolicy.apply(base,item,channel,"7:8",1,
                AdStudioPolicy.defaults(channel),"typography"),channel)
            assertEquals(service,prepared.motion!!.direction=="kinetic")
            assertEquals(!service,prepared.studio!!.optBoolean(AdStudioPolicy.PHOTO_STAGE))
            assertTrue(prepared.studio.optBoolean(AdStudioPolicy.PORTRAIT_ART))
        }
    }

    @Test fun sanaaCopyPreservesVerifiedSwimmingAndPrintIdentityAndDropsUnrelatedHooks() {
        val options=AdStudioPolicy.defaults("groups").put("templates",org.json.JSONArray(listOf("sanaa-discovery")))
        val goggles=listing().copy(title="Black Green Goggles",description="Swimming goggles with a green rim.")
        val ad=AmaraAdSpec.from(goggles).copy(attentionHook="A new idea starts with a closer look.")
        val prepared=AdStudioPolicy.apply(ad,goggles,"groups","7:8",1,options,"sanaa-discovery")
        assertEquals("Black Green Swimming Goggles",SanaaPhotoEvidence.campaignHeadline(prepared))
        assertEquals(goggles.title,prepared.catalogueTitle)
        assertFalse(prepared.attentionHook.contains("new idea"))
        val backpack=goggles.copy(title="Pugs Backpack",description="Pugs + Hugs print.")
        val p=AdStudioPolicy.apply(AmaraAdSpec.from(backpack),backpack,"groups","7:8",1,options,"sanaa-discovery")
        assertEquals("Pugs + Hugs.",SanaaPhotoEvidence.campaignHeadline(p))
        val unknown=backpack.copy(description="Backpack.")
        val u=AdStudioPolicy.apply(AmaraAdSpec.from(unknown),unknown,"groups","7:8",1,options,"sanaa-discovery")
        assertEquals("Pugs Backpack",SanaaPhotoEvidence.campaignHeadline(u))
    }
    private fun listing()=SokoListing("17","Office chair","Blue fabric. UGX 120,000 including the seat.",120000,
        "Furniture",1,0,2,"https://soko24.co/chair.jpg",JSONObject().put("slug","office-chair").put("shop_scope","7:8"))
    @Test fun hiddenPriceIsAbsentFromCaptionAndAllGeneratedBriefTextAfterPersistence() {
        val item=listing();val basic=AmaraAdSpec.from(item,businessName="Example Shop")
        val ad=AmaraCreativeDirector.forChannel(basic,item,AmaraCreativeDirector.Channel.STATUS,1)
        val opts=AdStudioPolicy.defaults("status").put("showPrice",false)
        val prepared=AdStudioPolicy.apply(ad,item,"status","7:8",1,opts,"editorial")
        val saved=AmaraAdSpec.fromJson(prepared.toJson())
        val text=listOf(saved.price,saved.headline,saved.motion!!.hook,saved.motion!!.detail,
            saved.motion!!.question,AdStudioPolicy.caption(saved,item,"status")).joinToString("\n")
        assertFalse(text.contains("120,000"));assertFalse(text.contains("UGX"))
        assertFalse(AdStudioPolicy.visible(saved,"showPrice"))
        assertTrue(AdStudioPolicy.caption(saved,item,"status").contains("Example Shop"))
        assertTrue(AdStudioPolicy.caption(saved,item,"status").contains("https://soko24.co/product/office-chair"))
    }
    @Test fun hidingPhoneRetainsAResponseRouteAndDoesNotLeakTheNumberIntoCaption() {
        val item=listing();val ad=AmaraAdSpec.from(item,"+256700123456","Example Shop")
        val opts=AdStudioPolicy.defaults("groups").put("showPhone",false)
        val result=AdStudioPolicy.apply(ad,item,"groups","7:8",2,opts,"square-calm")
        assertNull(result.whatsapp);assertFalse(AdStudioPolicy.caption(result,item,"groups").contains("256700123456"))
        assertThrows(IllegalArgumentException::class.java) {AdStudioPolicy.validate("groups",opts.put("showLink",false))}
        assertThrows(IllegalArgumentException::class.java) {AdStudioPolicy.apply(ad.copy(whatsapp=null),item,"groups","7:8",3,
            AdStudioPolicy.defaults("groups").put("showLink",false),"square-calm")}
    }
    @Test fun malformedChoicesAndAllDisabledActiveChannelCannotSilentlyFallBack() {
        for(options in listOf(JSONObject().put("templates",org.json.JSONArray()),
            JSONObject().put("templates",org.json.JSONArray(listOf("unobserved-layout"))),
            JSONObject().put("templates",org.json.JSONArray(listOf("square-calm","square-calm"))),
            JSONObject().put("showPrice","false"),JSONObject().put("hideBusiness",true)))
            assertThrows(IllegalArgumentException::class.java) {AdStudioPolicy.validate("groups",options)}
        assertFalse(AdStudioPolicy.validate("groups",JSONObject().put("enabled",false).put("templates",org.json.JSONArray())).getBoolean("enabled"))
    }
    @Test fun noStudioMetadataPreservesLegacyCreativeJsonAndVisibleFields() {
        val ad=AmaraAdSpec.from(listing(),businessName="Example Shop")
        assertFalse(ad.toJson().has("studio"));assertTrue(AdStudioPolicy.visible(ad,"showPrice"))
        assertEquals(ad.toJson().toString(),AmaraAdSpec.fromJson(ad.toJson()).toJson().toString())
    }

    @Test fun productLedArtworkAndCaptionRemoveOnlyTheGenericOpening() {
        val hook = "A new idea starts with a closer look."
        val title = "Gaming Monitor"
        val ad = AmaraAdSpec(title, "UGX 200,000", "+256700123456", "Example Shop", attentionHook = hook,
            motion = AmaraMotionPlan("photo-reveal", hook, "Ask about the display size.", "Check availability.", "description"))
        val ready = AdStudioPolicy.productLed(ad)

        assertEquals("", ready.attentionHook)
        assertEquals(title, ready.motion!!.hook)
        assertEquals(ad.motion!!.detail, ready.motion!!.detail)
        assertEquals(ad.price, ready.price)
        assertEquals(ad.whatsapp, ready.whatsapp)
        val offer = "$title — UGX 200,000\nCheck availability."
        assertEquals(offer, AdStudioPolicy.removeGenericOpening("$hook\n\n$offer"))
        assertEquals("Which screen size fits?\n$offer", AdStudioPolicy.removeGenericOpening("Which screen size fits?\n$offer"))
        val specific = ad.copy(attentionHook = "Which screen size fits?", motion = ad.motion!!.copy(hook = "Which screen size fits?"))
        assertEquals(specific, AdStudioPolicy.productLed(specific))
    }
    @Test fun amountFirstPricesAreHiddenWithoutRemovingProductSizesOrTheResponseRoute() {
        val item=listing().copy(description="Blue fabric at 120,000/=.")
        val basic=AmaraAdSpec.from(item,"+256700123456","Example Shop")
        val ad=AmaraCreativeDirector.forChannel(basic,item,AmaraCreativeDirector.Channel.STATUS,1)
        assertTrue(OfferingEvidence.fact(item).contains("120,000/="))
        val hidden=AdStudioPolicy.apply(ad,item,"status","7:8",1,
            AdStudioPolicy.defaults("status").put("showPrice",false),"editorial")
        val saved=AmaraAdSpec.fromJson(hidden.toJson())
        val copy=listOf(saved.price,saved.headline,saved.motion!!.hook,saved.motion!!.detail,
            saved.motion!!.question,AdStudioPolicy.caption(saved,item,"status")).joinToString("\n")
        assertFalse(copy.contains("120,000"));assertFalse(copy.contains("/="))
        assertTrue(copy.contains("+256700123456"))
        for (price in listOf("100,000/=","From 100,000/= per pair","UGX 100,000/="))
            assertEquals("Size 42",AdStudioPolicy.withoutPrices("Size 42 — $price"))
    }

}
