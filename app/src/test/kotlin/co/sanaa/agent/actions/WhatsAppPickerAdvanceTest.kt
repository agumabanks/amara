package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppPickerAdvanceTest {
    @Test fun waitsForDelayedNextWithoutSendingTwice() = runBlocking {
        var attempts=0;var sends=0
        val result=WhatsAppPickerAdvance.await({true},{sends++;false},{++attempts==4},{})
        assertEquals(WhatsAppPickerAdvance.Result.PREVIEW,result);assertEquals(4,attempts);assertEquals(4,sends)
    }
    @Test fun acceptedSendStopsImmediately() = runBlocking {
        var sends=0
        val result=WhatsAppPickerAdvance.await({true},{sends++;true},{fail("Must not press Next after Send");false},{fail("Must not wait after Send")})
        assertEquals(WhatsAppPickerAdvance.Result.DISPATCHED,result);assertEquals(1,sends)
    }
    @Test fun revokedPermissionNeverTaps() = runBlocking {
        assertEquals(WhatsAppPickerAdvance.Result.NOT_READY,WhatsAppPickerAdvance.await({false},{fail();false},{fail();false},{}))
    }
    @Test fun missingControlsStopWithinSixSeconds() = runBlocking {
        var waits=0
        assertEquals(WhatsAppPickerAdvance.Result.NOT_READY,WhatsAppPickerAdvance.await({true},{false},{false},{waits++}))
        assertEquals(24,waits)
    }
}
