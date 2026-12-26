package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test

class GroupPromotionReadinessTest {
    private fun row()=mapOf<String,Any>("promote" to true,"promotionsReady" to true,"paused" to false,"lastDispatchState" to "VERIFIED","intervalMinutes" to 60)
    @Test fun duplicateAliasesNeverShowAsReadyEvenIfEachSavedEntryIsLocallyUnique() {
        val original=row();val result=GroupPromotionReadiness.describe(original,2,true)
        assertEquals(false,result["promotionsReady"]);assertEquals("DESTINATION_REVIEW",result["promotionState"])
        assertEquals(true,original["promotionsReady"]);assertEquals(60,original["intervalMinutes"])
        assertEquals("DESTINATION_REVIEW",GroupPromotionReadiness.describe(row(),1,false)["promotionState"])
    }
    @Test fun deliveryReviewPermissionAndTheSavedScheduleAreDistinct() {
        assertEquals("SCHEDULED",GroupPromotionReadiness.describe(row(),1,true)["promotionState"])
        assertEquals("OFF",GroupPromotionReadiness.describe(row()+mapOf("promote" to false),1,true)["promotionState"])
        assertEquals("DELIVERY_REVIEW",GroupPromotionReadiness.describe(row()+mapOf("paused" to true,"lastDispatchState" to "UNCERTAIN"),1,true)["promotionState"])
        assertEquals("HELD",GroupPromotionReadiness.describe(row()+mapOf("paused" to true,"lastDispatchState" to "NOT_STARTED"),1,true)["promotionState"])
    }

    @Test fun olderUnresolvedRecoveryIsVisibleDespiteALaterScheduleResult() {
        for(state in listOf("VERIFIED","NOT_STARTED")) {
            val original=row()+mapOf("paused" to true,"lastDispatchState" to state,
                "lastCheckPassed" to false,"lastCheck" to GroupPromotionReadiness.PRIOR_DISPATCH_REVIEW)
            val result=GroupPromotionReadiness.describe(original,1,true)
            assertEquals("DELIVERY_REVIEW",result["promotionState"])
            assertEquals(true,result["deliveryReviewRequired"])
            assertEquals(state,original["lastDispatchState"])
            assertEquals(true,GroupPromotionReadiness.describe(original+mapOf("lastCheckPassed" to true,"priorDeliveryHold" to true),1,true)["deliveryReviewRequired"])
            assertEquals(false,GroupPromotionReadiness.describe(original+mapOf("paused" to false),1,true)["deliveryReviewRequired"])
            assertEquals(false,GroupPromotionReadiness.describe(original+mapOf("lastCheckPassed" to true),1,true)["deliveryReviewRequired"])
            assertEquals(false,GroupPromotionReadiness.describe(original+mapOf("lastCheck" to "Shop needs recovery"),1,true)["deliveryReviewRequired"])
        }
        assertEquals(true,GroupPromotionReadiness.describe(row()+mapOf("paused" to true,"lastDispatchState" to "CLAIMED"),1,true)["deliveryReviewRequired"])
    }
}
