package co.sanaa.agent.core.promote

import org.junit.Assert.*
import org.junit.Test

class UploadedOfferRenditionTest {
    private val offer=UploadedOffer("00000000-0000-0000-0000-000000000001","a".repeat(64),"b".repeat(64),"video/mp4","Public offer",0)
    @Test fun legacyStatusKeepsItsOriginalHashAndResponsiveStatusBindsTheApprovedPortrait() {
        assertEquals(offer.originalDigest,offer.statusDigest)
        assertTrue(offer.valid())
        val responsive=offer.copy(statusDigest=offer.portraitDigest)
        assertTrue(responsive.valid());assertEquals(responsive.portraitDigest,responsive.statusDigest)
    }
    @Test fun anInvalidStatusHashCannotBecomeAValidUploadedCampaign() {
        assertFalse(offer.copy(statusDigest="unknown").valid())
    }
}
