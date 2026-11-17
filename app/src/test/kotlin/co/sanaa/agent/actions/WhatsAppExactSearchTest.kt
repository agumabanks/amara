package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppExactSearchTest {
    @Test fun unicodeDecoratedFullQueryCanFallBackWhileStillSelectingOnlyExactGroup()=runBlocking {
        val queries=mutableListOf<String>()
        assertTrue(WhatsAppExactSearch.open(listOf("Synthetic Printing & Design ✦ Group","Synthetic Printing Design"),
            {true},{queries+=it;true},{it=="Synthetic Printing Design"},{}))
        assertEquals(listOf("Synthetic Printing & Design ✦ Group","Synthetic Printing Design"),queries)
    }
    @Test fun ambiguousOrPartialRowsNeverBecomeSuccessfulAfterShorteningTheQuery()=runBlocking {
        var reads=0
        assertFalse(WhatsAppExactSearch.open(listOf("Full Group Name","Full Group"),{true},{true},{reads++;false},{}))
        assertEquals(40,reads)
    }
    @Test fun correctFirstResultDoesNotChangeQueryAndForegroundLossStopsFallback()=runBlocking {
        val entered=mutableListOf<String>()
        assertTrue(WhatsAppExactSearch.open(listOf("Full Name","Full"),{true},{entered+=it;true},{true},{}))
        assertEquals(listOf("Full Name"),entered)
        var active=true
        assertFalse(WhatsAppExactSearch.open(listOf("Full Name","Full"),{active},{true},{active=false;false},{}))
    }
}
