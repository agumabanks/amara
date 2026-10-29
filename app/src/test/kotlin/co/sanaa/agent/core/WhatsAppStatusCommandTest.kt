package co.sanaa.agent.core

import org.junit.Assert.*
import org.junit.Test

class WhatsAppStatusCommandTest {
    @Test fun observedReadOnlyRequestsHaveADirectAnswer() {
        for (text in listOf("Check WhatsApp status. Read only. Do not send or publish anything.",
            "Amara status 324", "check status", "status please", "Amara, please show WhatsApp status?"))
            assertTrue(text,WhatsAppStatusCommand.matches(text))
    }
    @Test fun compositeActionsAndConsultationAnswersNeverBecomeReadOnlyQueries() {
        for (text in listOf("check status then send hello", "status; approve all", "ASK-123 status",
            "post WhatsApp status", "send status", "change status", "status approve", "status\nthen reply",
            "reply to status please", "Amara status 324 send now", "private status for customer"))
            assertFalse(text,WhatsAppStatusCommand.matches(text))
    }
    @Test fun disconnectedOrDisabledStateIsReportedWithoutClaimingDelivery() {
        val result=WhatsAppStatusCommand.render(WhatsAppStatusCommand.Snapshot(false,false,true,false,false,true,30,false,false,false))
        assertTrue(result.contains("automation off"));assertTrue(result.contains("follow-ups on"))
        assertTrue(result.contains("Amara owner switch off"));assertTrue(result.contains("queued work remains held"))
        assertTrue(result.contains("30 seconds"));assertTrue(result.contains("needs attention"))
        assertTrue(result.contains("do not prove"));assertTrue(result.contains("did not send"))
    }
    @Test fun enabledWhatsAppSettingsDoNotClaimEffectiveWorkWhenOwnerSwitchIsOff() {
        val result=WhatsAppStatusCommand.render(WhatsAppStatusCommand.Snapshot(true,true,true,true,true,true,0,true,true,false))
        assertTrue(result.contains("automation on"))
        assertTrue(result.contains("Amara owner switch off"))
        assertTrue(result.contains("new work is paused and queued work remains held"))
        assertTrue(result.contains("do not prove incoming-message coverage"))
    }
}
