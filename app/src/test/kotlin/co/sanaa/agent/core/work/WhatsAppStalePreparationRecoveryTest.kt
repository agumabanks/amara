package co.sanaa.agent.core.work

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WhatsAppStalePreparationRecoveryTest {
    private val stale = listOf(
        "WhatsApp conversation changed before send; reply held",
        "WhatsApp thread changed during reply preparation; stale draft held without sending",
        "Originating conversation changed during reply preparation")

    @Test fun exactPreDispatchStopsRemainInspectableAfterRecentWindow() {
        stale.forEach { assertTrue(it, UnfinishedWhatsAppRecovery.preparationFailure(it)) }
    }

    @Test fun sendBoundaryFailuresAndUncertaintyNeverGainPreparationPermission() {
        listOf("WhatsApp thread changed before dispatch; stale draft held",
            "Delivery uncertain: thread changed",
            "Send not completed: WhatsApp thread changed",
            "Reply model preparation failed: UNKNOWN; no send attempted",
            "Thread changed", "").forEach {
            assertFalse(it, UnfinishedWhatsAppRecovery.preparationFailure(it))
        }
    }

    @Test fun staleRecoveryStillNeedsBoundedFreshWindowAndIdentity() {
        val p = JSONObject().put("inbound", true).put("shop_scope", "shop")
            .put("conversation_identity", "buyer").put("unfinished_recovery_count", 1)
            .put("unfinished_recovery_at", 1000L).put("previous_review_reason", stale[1])
        assertTrue(UnfinishedWhatsAppRecovery.activePreparationWindow(p, 601000L, 2000L))
        assertFalse(UnfinishedWhatsAppRecovery.activePreparationWindow(p, 601000L, 601001L))
        p.put("conversation_identity", "")
        assertFalse(UnfinishedWhatsAppRecovery.activePreparationWindow(p, 601000L, 2000L))
    }
}
