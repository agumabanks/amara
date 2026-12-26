package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppOriginRecoveryTest {
    @Test fun slowRoutesKeepTheirFullReadBudgetAndFastRoutesStartEarlier() {
        for (ready in listOf(0, 17, 30)) {
            val window = WhatsAppOriginRecovery.ReadWindow()
            val reads = (0 until 60).mapNotNull { attempt ->
                window.slot(attempt) { attempt >= ready }?.let { attempt to it }
            }
            val start = maxOf(10, ready)
            assertEquals(listOf(start to 30, start + 10 to 40, start + 20 to 50), reads)
        }
    }

    @Test fun originalMessageSeveralViewportsAwayGetsThreeBoundedReadAttempts() = runBlocking {
        var page=0
        var found=false
        for(attempt in 0 until 60) {
            if(page==3) { found=true; break }
            WhatsAppOriginRecovery.seek(attempt,false,{true},{true},{false},{page++;true})
        }
        assertTrue(found)
        assertEquals(3,page)
    }
    @Test fun lostHeaderOrOwnerTakeoverAfterJumpCannotScrollAnotherChat() = runBlocking {
        for(ownerTakeover in listOf(false,true)) {
            var allowed=true;var exact=true
            assertFalse(WhatsAppOriginRecovery.seek(30,false,{allowed},{exact},
                {if(ownerTakeover)allowed=false else exact=false;false},
                {error("Cannot scroll after losing original conversation/control")}))
        }
    }
    @Test fun expandedMessageAndUnscheduledAttemptsDoNotNavigate() = runBlocking {
        for(attempt in listOf(0,10,20,31,59))
            assertFalse(WhatsAppOriginRecovery.seek(attempt,false,{true},{true},{error("Unexpected jump")},{error("Unexpected scroll")}))
        assertFalse(WhatsAppOriginRecovery.seek(30,true,{true},{true},{error("Keep expanded origin")},{error("Keep expanded origin")}))
    }
    @Test fun successfulJumpDoesNotAlsoScrollPastTheOriginalMessage() = runBlocking {
        assertTrue(WhatsAppOriginRecovery.seek(30,false,{true},{true},{true},{error("Already jumped")}))
    }
}
