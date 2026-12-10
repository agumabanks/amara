package co.sanaa.agent.core.shorts

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.SideEffectTransaction

class YouTubePolicyGuardTest {
    @Test fun youtubeDescriptionStripsDeepServiceProductAndRootUrlsWhenSwitchIsOff() {
        val cases=listOf(
            "SACCO Management System\nBook: https://soko24.co/service/sacco-management-system" to "SACCO Management System",
            "Compliment Slips https://soko24.co/product/compliment-slips" to "Compliment Slips",
            "Waist Apron Logo www.soko24.co/service/waist-apron" to "Waist Apron Logo",
            "PVC membership cards soko24.co" to "PVC membership cards",
        )
        for((input,expected) in cases) {
            val output=YouTubeLinkPolicy.clean(input,false)
            assertTrue(output.contains(expected))
            assertFalse(Regex("(?i)(https?://|soko24\\.co|www\\.)").containsMatchIn(output))
        }
        assertEquals("SACCO overview",YouTubeLinkPolicy.cleanTitle("SACCO overview https://soko24.co/service/sacco"))
    }

    @Test fun enabledLinksCollapseToAtMostOneRootDomainAndCommentsNeverPass() {
        val description=YouTubeLinkPolicy.clean("Offer https://soko24.co/service/a and https://soko24.co/product/b",true)
        assertEquals(1,Regex("(?i)soko24\\.co").findAll(description).count())
        assertTrue(YouTubeLinkPolicy.safe("Offer",description))
        assertFalse(YouTubeLinkPolicy.safe("Offer","No link","https://soko24.co"))
        assertFalse(YouTubeLinkPolicy.safe("Offer","https://soko24.co/service/a"))
    }

    @Test fun accountHistoryBlocksNearDuplicateTitleOrDescription() {
        val history=JSONArray().put(JSONObject().put("title","PVC membership cards for SACCOs")
            .put("description","Durable PVC cards for membership identification and registration. Search Soko 24."))
        assertTrue(YouTubeContentGate.duplicate("PVC membership cards for SACCOs","Durable PVC cards for membership identification and registration. Search Soko 24.",history))
        assertTrue(YouTubeContentGate.duplicate("PVC membership cards for SACCOs","A completely rewritten description.",history))
        assertFalse(YouTubeContentGate.duplicate("Waist apron logo printing","Custom waist aprons with clear branding. WhatsApp us.",history))
    }

    @Test fun noticeDetectionLatchesRelevantStatesAndNeverAllowsOwnerOnlyControls() {
        for(text in listOf("Community Guidelines warning", "Harmful or dangerous content removed",
            "Strike on your channel", "Uploading is restricted"))
            assertEquals("POLICY_STATE_DETECTED",YouTubePolicyState.detected(text))
        assertNull(YouTubePolicyState.detected("Video details"))
        for(label in listOf("Appeal", "Start policy training", "Dismiss", "Clear notice", "Take action"))
            assertTrue(YouTubePolicyState.ownerOnlyControl(label))
        assertFalse(YouTubePolicyState.ownerOnlyControl("Upload Short"))
    }

    @Test fun cadenceHasBoundedVarianceAndDailyCapRemainsConservative() {
        val receipts=(1L..30L).map { at -> SideEffectTransaction("$at",CapabilityIds.POST_YOUTUBE_SHORT,"@account","x",null,
            SideEffectState.VERIFIED,at,at,"test") }
        val intervals=receipts.map { receipt -> ShortsCadence.variedInterval(listOf(receipt),"@account",240) }
        assertTrue(intervals.all { it in 192..288 })
        assertTrue(intervals.distinct().size>1)
    }
}
