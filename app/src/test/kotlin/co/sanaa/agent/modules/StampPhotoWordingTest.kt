package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StampPhotoWordingTest {
    @Test fun actualCopyListingCannotUseApprovedOrUnreadableGalleryText() {
        assertEquals("COPY",StampPhotoWording.expected("Self-Inking Stamp - COPY - Black Ink"))
        assertFalse(StampPhotoWording.matches("COPY","APPROVED\nBY: DATE:"))
        assertFalse(StampPhotoWording.matches("COPY",""))
        assertFalse(StampPhotoWording.matches("COPY","COPY APPROVED"))
        assertTrue(StampPhotoWording.matches("COPY","COPY\nBlack ink"))
    }
    @Test fun customStampsAndNonStampItemsDoNotInferPreprintedWording() {
        listOf("Company stamp", "Custom COPY stamp", "Personalised approved stamp", "Copy paper", "Stamp - COPY / APPROVED")
            .forEach { assertNull(it,StampPhotoWording.expected(it)) }
        assertEquals("PAID",StampPhotoWording.expected("Self-inking PAID stamp"))
    }
    @Test fun exactWordsExcludeSubstringAndConflictingVariants() {
        assertFalse(StampPhotoWording.matches("PAID","UNPAID"))
        assertFalse(StampPhotoWording.matches("PAID","PAID / RECEIVED"))
        assertFalse(StampPhotoWording.matches("UNKNOWN","UNKNOWN"))
        assertTrue(StampPhotoWording.matches("RECEIVED","received"))
    }
    @Test fun wordingSurvivesBindingAndGenericSpecKeepsItsOldSerialization() {
        val item=SokoListing("29281","Self-Inking Stamp - COPY - Black Ink","Pre-inked COPY stamp in black ink",35000,"",1,0,null,
            "https://soko24.co/copy.jpg",JSONObject().put("slug","copy-stamp"))
        val spec=AmaraAdSpec.from(item,headline="Self-inking Stamp")
        assertEquals("COPY",spec.stampWording);assertEquals(spec,AmaraAdSpec.fromJson(spec.toJson()))
        val generic=spec.copy(stampWording="")
        assertFalse(generic.toJson().has("stamp_wording"))
        assertEquals("",AmaraAdSpec.fromJson(generic.toJson()).stampWording)
        assertNotEquals(spec.toJson().toString(),generic.toJson().toString())
    }
}
