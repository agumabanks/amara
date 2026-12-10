package co.sanaa.agent.modules

import co.sanaa.agent.core.work.*
import org.junit.Assert.*
import org.junit.Test

class TikTokNotificationObservationTest {
    @Test fun onlyVerifiedInboxReceiptsCanBecomeDone() {
        assertEquals(WorkStatus.DONE,TikTokNotificationObservation.status("VERIFIED"))
        assertNull(TikTokNotificationObservation.failure("VERIFIED"))
        for(state in listOf(null,"","NEW","UNKNOWN","SKIPPED","NEEDS_REVIEW","FAILED","RESERVED","UNCERTAIN"))
            assertNotEquals(WorkStatus.DONE,TikTokNotificationObservation.status(state))
    }
    @Test fun deliberateModelSkipIsNotAReplyOrFailure() {
        assertEquals(WorkStatus.SKIPPED,TikTokNotificationObservation.status("SKIPPED"))
        assertNull(TikTokNotificationObservation.failure("SKIPPED"))
    }
    @Test fun ownerReviewReasonSurfacesWithoutAutomaticRetry() {
        assertEquals(WorkStatus.ESCALATED,TikTokNotificationObservation.status("NEEDS_REVIEW"))
        val f=TikTokNotificationObservation.failure("NEEDS_REVIEW","Exact row not proven")!!
        assertEquals("Exact row not proven",f.summary);assertFalse(f.recoverable)
    }
    @Test fun unknownOrReservedEffectsKeepTheirNoReplayHold() {
        for(state in listOf("UNCERTAIN","RESERVED")) {
            assertEquals(WorkStatus.PARTIAL,TikTokNotificationObservation.status(state))
            assertFalse(TikTokNotificationObservation.failure(state)!!.recoverable)
        }
    }
    @Test fun missingAndUnfinishedRecordsNeverHideAsSuccessfulDelivery() {
        assertEquals(WorkStatus.SKIPPED,TikTokNotificationObservation.status(null))
        assertEquals(WorkStatus.FAILED,TikTokNotificationObservation.status("NEW"))
        assertNotNull(TikTokNotificationObservation.failure(null))
        assertNotNull(TikTokNotificationObservation.failure("NEW"))
    }
    @Test fun notificationCannotBeReboundToAnotherShopOrAccount() {
        assertTrue(TikTokNotificationBinding.matches("708:128","@sanaamedia","708:128","@SanaaMedia"))
        assertFalse(TikTokNotificationBinding.matches("708:128","@sanaamedia","319:37","@sanaamedia"))
        assertFalse(TikTokNotificationBinding.matches("708:128","@sanaamedia","708:128","@soko24.co"))
    }
    @Test fun legacyBlankOrInvalidAccountBindingsRequireReview() {
        assertFalse(TikTokNotificationBinding.matches("","@sanaamedia","708:128","@sanaamedia"))
        assertFalse(TikTokNotificationBinding.matches("708:128","","708:128","@sanaamedia"))
        assertFalse(TikTokNotificationBinding.matches("708:128","Sanaa Media","708:128","Sanaa Media"))
    }
}
