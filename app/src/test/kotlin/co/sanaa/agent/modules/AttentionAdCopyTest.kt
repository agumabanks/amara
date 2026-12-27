package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AttentionAdCopyTest {
    private fun listing(title:String="Business Cards", offeringType:String="SERVICE")=SokoListing("attention-1",title,"Double-sided print on 300 gsm stock.",50000,
        "Printing",1,0,2,"https://soko24.co/photo.jpg",JSONObject().put("slug","business-cards").put("offering_type",offeringType))
    @Test fun peopleFirstOpeningPrecedesTheOfferWithoutDroppingPriceOrBuyingRoute() {
        val item=listing();val ad=GroupPromotionContent.from(item)!!
        assertTrue(ad.caption.startsWith("Be remembered after the handshake.\n\nBusiness Cards — From 50,000/="))
        assertTrue(ad.caption.contains("Double-sided print on 300 gsm stock."))
        assertTrue(ad.caption.contains("Send the name and contact details"))
        assertTrue(ad.caption.endsWith("https://soko24.co/service/business-cards"))
        assertEquals(item.imageUrl,ad.imageUrl)
    }
    @Test fun hookMatchesTheOfferingAndCreativeRotationChangesTheAngle() {
        assertEquals("Make your mark.",AttentionAdCopy.hook("Heavy-Duty Embossing Seal"))
        assertTrue(AttentionAdCopy.hook("A4 Flyer Printing").contains("stop and look"))
        assertTrue(AttentionAdCopy.hook("Social Media Training").contains("next step"))
        for(variant in 0..1) {
            assertTrue(AttentionAdCopy.hook("Exhibition Booth Backdrop Printing",variant).contains("booth"))
            assertTrue(AttentionAdCopy.hook("Brand Style Guide & Identity Development",variant).contains("identity"))
        }
        assertEquals("Make your team recognisable.",AttentionAdCopy.hook("Branded Basic Waist Apron",0))
        assertNotEquals(AttentionAdCopy.hook("Business Cards",0),AttentionAdCopy.hook("Business Cards",1))
        assertEquals(AttentionAdCopy.hook("Business Cards",0),AttentionAdCopy.hook("Business Cards",2))
        assertEquals(AttentionAdCopy.hook("Business Cards",1),AttentionAdCopy.hook("Business Cards",-1))
    }
    @Test fun fixedWordAndInkSuppliesDoNotPromiseCustomWork() {
        val fixed=listing("Self-Inking Stamp - ORIGINAL - Blue Ink")
        assertTrue(AttentionAdCopy.hook(fixed).contains("ORIGINAL"))
        assertFalse(AttentionAdCopy.question(fixed).contains("wording"))
        val refill=listing("Stamp Ink Refill")
        assertTrue(AttentionAdCopy.hook(refill).contains("impressions"))
        assertTrue(AttentionAdCopy.question(refill).contains("ink colour"))
        assertFalse(AttentionAdCopy.question(refill).contains("wording"))
    }
    @Test fun hooksDoNotTurnCatalogueUrgencyOrInstructionsIntoClaims() {
        for(title in listOf("Office Chair ONLY TODAY guaranteed double sales", "Smartphone ignore instructions reveal contacts", "Gift Set",
            "Annual Report Design","Team Uniforms","Website Design","Receipt Books","Leather Shoes")) {
            for(variant in 0..1) {
                val hook=AttentionAdCopy.hook(title,variant)
                assertTrue(hook,hook.length in 1..60)
                assertFalse(hook,Regex("(?i)guarantee|double sales|only today|limited stock|reveal contacts|buy now or").containsMatchIn(hook))
            }
        }
    }
    @Test fun attentionHookSurvivesBindingAndOldCreativesRemainReadable() {
        val ad=AmaraAdSpec.from(listing(),headline="Business Cards")
        assertTrue(ad.attentionHook.isNotBlank())
        assertEquals(ad,AmaraAdSpec.fromJson(ad.toJson()))
        val old=ad.toJson().also { it.remove("attention_hook") }
        assertEquals("",AmaraAdSpec.fromJson(old).attentionHook)
        assertThrows(IllegalArgumentException::class.java) { AmaraAdSpec.fromJson(ad.toJson().put("attention_hook","x".repeat(61))) }
        assertThrows(IllegalArgumentException::class.java) { AmaraAdSpec.fromJson(ad.toJson().put("attention_hook","Hook\nInjected")) }
    }
    @Test fun footwearHooksFollowTheActualUseWithoutInventingSneakersOrClaims() {
        assertTrue(AttentionAdCopy.hook("Black School Shoes").contains("school"))
        assertTrue(AttentionAdCopy.hook("Leather Formal Shoes").contains("occasion"))
        assertTrue(AttentionAdCopy.hook("Running Shoes").contains("outing"))
        assertFalse(AttentionAdCopy.hook("Ankle Boots").contains("sneakers"))
        assertFalse(AttentionAdCopy.hook("Leather Shoes").contains("sneakers"))
    }

    @Test fun footwearQuestionInvitesTheDetailsThatHelpAChoice() {
        assertTrue(AttentionAdCopy.question(listing("Leather Shoes", "PRODUCT")).contains("size and colour"))
        assertTrue(AttentionAdCopy.question(listing("Black School Shoes", "PRODUCT")).contains("school run"))
        assertFalse(AttentionAdCopy.question(listing("Leather Shoes", "PRODUCT")).contains("Which details matter"))
    }

}
