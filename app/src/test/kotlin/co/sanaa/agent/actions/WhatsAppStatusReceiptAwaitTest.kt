package co.sanaa.agent.actions

import co.sanaa.agent.core.VerificationEvidence
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppStatusReceiptAwaitTest {
    @Test fun aViewerThatClosesBeforeCaptionEvidenceIsReopenedReadOnly()=runBlocking {
        var at=0L;var opens=0;var reads=0
        val receipt=WhatsAppStatusReceiptAwait.await(open={opens++;true},
            observe={reads++;if(opens>=2)verified() else VerificationEvidence.impossible("Viewer closed")},
            expand={false},settle={at+=1000},now={at},timeoutMs=10000,viewerPresent={opens>=2})
        assertTrue(receipt.verified);assertEquals(2,opens);assertEquals(4,reads)
    }
    private fun verified()=VerificationEvidence(true,1.0,"com.whatsapp","PUBLISHED",1L)
    @Test fun lateUploadReopensOwnerStatusUntilTheExactReceiptCanBeRead()=runBlocking {
        var at=0L;var opens=0;var reads=0
        val receipt=WhatsAppStatusReceiptAwait.await(open={++opens>=3},observe={reads++;verified()},
            expand={false},settle={at+=1000},now={at},timeoutMs=10000)
        assertTrue(receipt.verified);assertEquals(3,opens);assertEquals(1,reads)
    }
    @Test fun unavailableOwnerStatusStaysUnverifiedWithoutReadingAComposerAsPublication()=runBlocking {
        var at=0L;var reads=0;var expansions=0
        val receipt=WhatsAppStatusReceiptAwait.await(open={false},observe={reads++;verified()},
            expand={expansions++;true},settle={at+=1000},now={at},timeoutMs=3000)
        assertFalse(receipt.verified);assertEquals(0,reads);assertEquals(0,expansions)
    }
    @Test fun aTruncatedCaptionGetsOneExpansionAndStillNeedsReadOnlyReceiptEvidence()=runBlocking {
        var at=0L;var expanded=false;var expansions=0
        val receipt=WhatsAppStatusReceiptAwait.await(open={true},
            observe={if(expanded)verified() else VerificationEvidence.impossible("Caption incomplete")},
            expand={expansions++;expanded=true;true},settle={at+=1000},now={at},timeoutMs=3000)
        assertTrue(receipt.verified);assertEquals(1,expansions)
    }
}
