package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppRoutedInspectionTest {
    private val chat=WhatsAppRoutedInspection.Frame(7,"com.whatsapp",true,false)
    @Test fun olderScrollPositionMustReachTheLatestMessagesBeforeReading() = runBlocking {
        var samples=0;var moves=0;var reads=0
        assertEquals("Latest incoming",WhatsAppRoutedInspection.read("route","Buyer",{true},{true},
            {chat.copy(atLatest=samples>=4)},{reads++;"Latest incoming"},{samples++},{moves++;true}))
        assertEquals(1,moves);assertEquals(1,reads);assertEquals(4,samples)
    }
    @Test fun unresolvedOldScrollPositionCannotInventAFreshIncoming() = runBlocking {
        var moves=0
        assertNull(WhatsAppRoutedInspection.read("route","Buyer",{true},{true},{chat.copy(atLatest=false)},
            {fail("Old visible message is not a fresh incoming");"Never"},{},{moves++;true}))
        assertEquals(1,moves)
    }
    @Test fun oldMessageMayBeOffScreenButExactOwnedRouteCanReadCurrentThread() = runBlocking {
        var opens=0;var reads=0;var samples=0
        val result=WhatsAppRoutedInspection.read("owned-route","Synthetic buyer",{true},{opens++;true},
            {if(samples++<3)null else chat},{reads++;"Fresh complete incoming"},{})
        assertEquals("Fresh complete incoming",result);assertEquals(1,opens);assertEquals(1,reads)
    }
    @Test fun absentRouteCannotReadAnAlreadyVisibleMatchingChat() = runBlocking {
        assertNull(WhatsAppRoutedInspection.read("owned-route","Synthetic buyer",{true},{false},{chat},
            {fail("No route proof");"Never"},{}))
    }
    @Test fun foreignChatDraftAndMissingHeaderCannotBeRead() = runBlocking {
        for(frame in listOf(chat.copy(packageName="other.app"),chat.copy(exactHeader=false),
            chat.copy(draftVisible=true),chat.copy(window=-1))) {
            var waits=0
            assertNull(WhatsAppRoutedInspection.read("owned-route","Synthetic buyer",{true},{true},{frame},
                {fail("Unbound or owner draft");"Never"},{waits++}))
            assertEquals(30,waits)
        }
    }
    @Test fun permissionOrOwnerActivityLossPreventsObservation() = runBlocking {
        var allowed=true
        assertNull(WhatsAppRoutedInspection.read("owned-route","Synthetic buyer",{allowed},{allowed=false;true},
            {chat},{fail("Owner took over");"Never"},{}))
    }
    @Test fun changedWindowOrDraftDuringReadInvalidatesResult() = runBlocking {
        for(after in listOf(chat.copy(window=8),chat.copy(draftVisible=true),chat.copy(exactHeader=false),null)) {
            var reads=0
            assertNull(WhatsAppRoutedInspection.read("owned-route","Synthetic buyer",{true},{true},
                {if(reads==0)chat else after},{reads++;"Unstable thread"},{}))
            assertEquals(1,reads)
        }
    }
    @Test fun blankIdentityAndOwnerStopNeverOpenAnyRoute() = runBlocking {
        for((identity,label,allowed) in listOf(Triple("","Buyer",true),Triple("route","",true),Triple("route","Buyer",false))) {
            assertNull(WhatsAppRoutedInspection.read(identity,label,{allowed},{fail("No navigation");false},
                {chat},{"Never"},{}))
        }
    }
}
