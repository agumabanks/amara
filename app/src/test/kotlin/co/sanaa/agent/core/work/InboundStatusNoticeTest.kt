package co.sanaa.agent.core.work

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class InboundStatusNoticeTest {
    private fun item(message:String="Reacted to your status using your 😍 sticker") = WorkItem(
        "wa-inbound:synthetic-status-notice",Domain.WHATSAPP,WorkKind.WA_REPLY_INBOUND,
        JSONObject().put("inbound",true).put("trusted_whatsapp_notification",true).put("message",message),
        baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
    @Test fun onlyExactTrustedQueuedStatusNoticeCanBeSkippedWithoutNavigationOrDeliveryClaim() {
        assertTrue(InboundStatusNotice.matches(item()))
        assertFalse(InboundStatusNotice.matches(item("😍")))
        assertFalse(InboundStatusNotice.matches(item("Is it available?")))
    }
    @Test fun untrustedGroupManagerAndMissedCallWorkNeverUsesStatusNoticeSkip() {
        for(flag in listOf("inbound","trusted_whatsapp_notification")) {
            val i=item();i.payload.put(flag,false);assertFalse(flag,InboundStatusNotice.matches(i))
        }
        for(flag in listOf("is_group","is_missed_call","manager_command_candidate")) {
            val i=item();i.payload.put(flag,true);assertFalse(flag,InboundStatusNotice.matches(i))
        }
        assertFalse(InboundStatusNotice.matches(item().copy(kind=WorkKind.WA_FOLLOWUP)))
    }
}
