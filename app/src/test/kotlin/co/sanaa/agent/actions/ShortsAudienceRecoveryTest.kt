package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class ShortsAudienceRecoveryTest {
    @Test fun detailsCanExposePlaceholderOrRememberedChoice() {
        for (row in listOf("Select audience","Yes, it's made for kids","No, it's not made for kids","Made for kids"))
            assertEquals(row,ShortsDispatchGuards.audienceControl(listOf("Add details",row)))
        assertTrue(ShortsDispatchGuards.audienceMatches(listOf("Add details","Made for kids"),true))
        assertFalse(ShortsDispatchGuards.audienceMatches(listOf("Add details","No, it's not made for kids"),true))
    }
    @Test fun selectionPageOrAmbiguousDetailsCannotProvideARow() {
        assertNull(ShortsDispatchGuards.audienceControl(listOf("Select audience","Yes, it's made for kids","No, it's not made for kids")))
        assertNull(ShortsDispatchGuards.audienceControl(listOf("Add details","Yes, it's made for kids","No, it's not made for kids")))
        assertNull(ShortsDispatchGuards.audienceControl(listOf("Add details","Choose anything")))
    }
}
