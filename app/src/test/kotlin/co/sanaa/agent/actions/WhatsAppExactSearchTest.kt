package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppExactSearchTest {
    @Test fun unicodeDecoratedFullQueryCanFallBackWhileStillSelectingOnlyExactGroup()=runBlocking {
        val queries=mutableListOf<String>()
        assertTrue(WhatsAppExactSearch.open(listOf("Synthetic Printing & Design ✦ Group","Synthetic Printing Design"),
            {true},{queries+=it;true},{it=="Synthetic Printing Design"},{true},{}))
        assertEquals(listOf("Synthetic Printing & Design ✦ Group","Synthetic Printing Design"),queries)
    }
    @Test fun ambiguousOrPartialRowsNeverBecomeSuccessfulAfterShorteningTheQuery()=runBlocking {
        var reads=0
        assertFalse(WhatsAppExactSearch.open(listOf("Full Group Name","Full Group"),{true},{true},{reads++;false},{true},{}))
        assertEquals(40,reads)
    }
    @Test fun correctFirstResultDoesNotChangeQueryAndForegroundLossStopsFallback()=runBlocking {
        val entered=mutableListOf<String>()
        assertTrue(WhatsAppExactSearch.open(listOf("Full Name","Full"),{true},{entered+=it;true},{true},{true},{}))
        assertEquals(listOf("Full Name"),entered)
        var active=true
        assertFalse(WhatsAppExactSearch.open(listOf("Full Name","Full"),{active},{true},{active=false;false},{true},{}))
    }

    @Test fun acceptedTapsWithoutConversationProofRemainUnconfirmedAndBounded()=runBlocking {
        var selected=0
        var confirmed=0
        assertFalse(WhatsAppExactSearch.open(listOf("Synthetic Full Group","Synthetic Full"),
            {true},{true},{selected++;true},{confirmed++;false},{}))
        assertEquals(1,selected)
        assertEquals(12,confirmed)
    }

    @Test fun delayedConversationHeaderNeedsOnlyOneSelection()=runBlocking {
        var selected=0
        var settled=0
        assertTrue(WhatsAppExactSearch.open(listOf("Synthetic Full Group"),
            {true},{true},{selected++;true},{settled==2},{settled++}))
        assertEquals(1,selected)
        assertEquals(2,settled)
    }

    @Test fun losingOwnerPermissionAfterAnAcceptedTapStopsBeforeConfirmation()=runBlocking {
        var allowed=true
        var confirmed=0
        assertFalse(WhatsAppExactSearch.open(listOf("Synthetic Full Group"),
            {allowed},{true},{true},{confirmed++;true},{allowed=false}))
        assertEquals(0,confirmed)
    }

    @Test fun resultOnFinalPollStillHasTimeToMountWithoutEnteringFallback()=runBlocking {
        var polls=0
        var checks=0
        assertTrue(WhatsAppExactSearch.open(listOf("Full Name","Full"),
            {true},{it=="Full Name"},{++polls == 20},{++checks == 6},{}))
        assertEquals(20,polls)
    }
}
