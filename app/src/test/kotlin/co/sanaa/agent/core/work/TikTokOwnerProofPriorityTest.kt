package co.sanaa.agent.core.work

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokOwnerProofPriorityTest {
    private fun item(key:String, manual:Boolean)=WorkItem(key,Domain.TIKTOK,WorkKind.TIKTOK_COMMENT_REPLY,
        JSONObject().put("manual_social_check",manual),baseValueKes=1000.0,urgencyHalfLifeHours=1.0,
        estimatedScreenSeconds=90,requires=setOf(Capability.SCREEN))
    @Test fun requestedProofHasNoRecurringLaneAndDoesNotYieldToScheduledPublication() {
        val proof=item("owner-community-proof:123",true)
        assertNull(BusinessActivityCycle.lane(proof))
        assertFalse(AtomicWorkPriority.yieldsToPublication(proof,true,true))
    }
    @Test fun ordinaryCommunityStillRespectsPublicationAndTurnLimits() {
        for(row in listOf(item("routine",true),item("owner-community-proof:123",false))) {
            assertEquals("community",BusinessActivityCycle.lane(row))
            assertTrue(AtomicWorkPriority.yieldsToPublication(row,true,true))
        }
    }
}
