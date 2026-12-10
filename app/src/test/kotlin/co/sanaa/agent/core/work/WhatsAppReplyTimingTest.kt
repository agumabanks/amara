package co.sanaa.agent.core.work

import org.junit.Assert.assertEquals
import org.junit.Test

class WhatsAppReplyTimingTest {
    @Test fun supportsInstantThirtyAndSixtySecondOwnerWindows() {
        assertEquals(100_000L, WhatsAppReplyTiming.eligibleAt(100_000L, 0))
        assertEquals(130_000L, WhatsAppReplyTiming.eligibleAt(100_000L, 30))
        assertEquals(160_000L, WhatsAppReplyTiming.eligibleAt(100_000L, 60))
    }

    @Test fun managerCommandsAndMissedCallsCanBypassTheCustomerWindow() {
        assertEquals(100_000L, WhatsAppReplyTiming.eligibleAt(100_000L, 60, bypass = true))
    }

    @Test fun invalidValuesDefaultToThirtySecondsWithoutOverflow() {
        assertEquals(30, WhatsAppReplyTiming.normalize(-1))
        assertEquals(30, WhatsAppReplyTiming.normalize(15))
        assertEquals(Long.MAX_VALUE, WhatsAppReplyTiming.eligibleAt(Long.MAX_VALUE, 60))
    }
}
