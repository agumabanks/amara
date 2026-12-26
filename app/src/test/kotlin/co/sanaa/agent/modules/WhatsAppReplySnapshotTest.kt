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
    @Test fun distinguishMissingRowsFromCorrectionsAndLostOrigin() = runBlocking {
        suspend fun reason(vararg values:WhatsAppChatContext?):String {
            var step=0
            var reason=""
            assertNull(WhatsAppReplySnapshot.stable({values[step++]},{},{reason=it}))
            return reason
        }
        val empty=ready.copy(threadEvidence="")
        assertEquals("origin_thread_empty",reason(empty,empty,empty,empty,empty))
        assertEquals("origin_thread_unstable",reason(empty,ready,empty,empty,ready))
        assertEquals("origin_no_longer_visible",reason(ready,null))
        assertEquals("origin_target_changed",reason(ready,ready.copy(target="Another")))
        assertEquals("origin_message_changed",reason(ready,ready.copy(latestMessageText="Correction")))
        assertEquals("origin_message_changed",reason(ready,ready.copy(latestMessageOutgoing=true)))
    }
    @Test fun stopOnCorrectionsNewTargetOrOwnerResponse() {
        assertNull(read(ready,ready.copy(threadEvidence="correction",latestMessageText="correction")))
        assertNull(read(ready,ready.copy(target="Someone else")))
        assertNull(read(ready,ready.copy(isGroup=true)))
        assertTrue(read(ready,ready.copy(alreadyAnswered=true))!!.alreadyAnswered)
    }
}
