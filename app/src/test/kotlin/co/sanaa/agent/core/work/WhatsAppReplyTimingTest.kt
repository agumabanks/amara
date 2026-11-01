package co.sanaa.agent.core.work

import org.junit.Assert.assertEquals
import org.junit.Test

class WhatsAppReplyTimingTest {
    @Test fun preparationOverlapsOwnerWindowButDispatchStillWaits() {
        val payload=org.json.JSONObject().put("inbound",true).put("prepare_during_owner_window",true)
            .put("inbound_observed_at",100_000L).put("owner_takeover_at",130_000L)
        assertEquals(100_000L,WhatsAppReplyTiming.preparationAt(payload))
        assertEquals(30_000L,WhatsAppReplyTiming.remainingOwnerWindow(130_000L,100_000L))
        assertEquals(12_000L,WhatsAppReplyTiming.remainingOwnerWindow(130_000L,118_000L))
        assertEquals(0L,WhatsAppReplyTiming.remainingOwnerWindow(130_000L,130_000L))
        assertEquals(0L,WhatsAppReplyTiming.remainingOwnerWindow(130_000L,140_000L))
        payload.remove("prepare_during_owner_window")
        assertEquals(130_000L,WhatsAppReplyTiming.preparationAt(payload))
    }

    @Test fun missingOrInvalidObservationCannotMovePreparationEarlier() {
        val payload=org.json.JSONObject().put("inbound",true).put("prepare_during_owner_window",true)
            .put("owner_takeover_at",130_000L)
        assertEquals(130_000L,WhatsAppReplyTiming.preparationAt(payload))
        payload.put("inbound_observed_at",140_000L)
        assertEquals(130_000L,WhatsAppReplyTiming.preparationAt(payload))
        payload.put("inbound_observed_at",100_000L).put("inbound",false)
        assertEquals(130_000L,WhatsAppReplyTiming.preparationAt(payload))
    }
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
