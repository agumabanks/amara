package co.sanaa.agent.modules

import co.sanaa.agent.actions.WhatsAppChatContext
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppReplySnapshotTest {
    private val ready=WhatsAppChatContext("Example",listOf("request"),false,null,
        threadEvidence="complete",latestMessageText="request",latestMessageComplete=true,latestMessageOutgoing=false)
    private fun read(vararg values:WhatsAppChatContext?) = runBlocking {
        var step=0
        WhatsAppReplySnapshot.stable({values[step++]},{})
    }
    @Test fun waitForTwoIdenticalNonemptyReadsBeforeDrafting() {
        val blank=ready.copy(threadEvidence="")
        assertEquals(ready,read(blank,ready.copy(threadEvidence="partial"),ready,ready))
        assertNull(read(blank,blank,blank,blank,blank))
        assertNull(read(ready,null))
    }
    @Test fun stopOnCorrectionsNewTargetOrOwnerResponse() {
        assertNull(read(ready,ready.copy(threadEvidence="correction",latestMessageText="correction")))
        assertNull(read(ready,ready.copy(target="Someone else")))
        assertNull(read(ready,ready.copy(isGroup=true)))
        assertTrue(read(ready,ready.copy(alreadyAnswered=true))!!.alreadyAnswered)
    }
}
