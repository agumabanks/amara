package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test
import co.sanaa.agent.core.work.WorkStatus

class TikTokCommunityObservationTest {
    @Test fun unchangedPostNavigationIsAnExplicitReaderFailureNotEmptySuccess() {
        assertEquals(WorkStatus.FAILED,TikTokCommunityObservation.status("DISCOVERY_STALLED",""))
        val failure=TikTokCommunityObservation.failure("DISCOVERY_STALLED","")!!
        assertEquals(co.sanaa.agent.core.work.FailureClass.UI_MISMATCH,failure.klass)
        assertTrue(failure.recoverable)
    }
    @Test fun validatedSkipAtSessionBoundaryIsNotAFalsePreparationFailure() {
        assertEquals("NO_RELEVANT_POST",TikTokCommunityObservation.budgetOutcome(1,"","skip"))
        assertEquals("NO_RELEVANT_POST",TikTokCommunityObservation.budgetOutcome(2,""))
    }
    @Test fun selectedCommentIsStillDeferredWhenThereIsNoDispatchBudget() {
        assertEquals("BUDGET_DEFERRED",TikTokCommunityObservation.budgetOutcome(1,"","comment"))
    }
    @Test fun timeoutOrFallbackDoesNotBecomeValidatedNoActionEvidence() {
        assertEquals("BUDGET_DEFERRED",TikTokCommunityObservation.budgetOutcome(0,"","skip"))
        assertEquals("BUDGET_DEFERRED",TikTokCommunityObservation.budgetOutcome(1,"TIMEOUT","skip"))
    }
    @Test fun configurationAndPolicyErrorsDoNotRetryLikeAnOutage() {
        for(kind in listOf("KEY_NOT_CONFIGURED","PERMANENT_CLIENT","POLICY_REJECTED"))
            assertFalse(TikTokCommunityObservation.failure("MODEL_DEFERRED","",kind)!!.recoverable)
    }
    @Test fun localPreparationFailureIsNotMislabelledAsNetwork() {
        val failure=TikTokCommunityObservation.failure("MODEL_DEFERRED","","LOCAL_PREPARATION_FAILURE")!!
        assertEquals(co.sanaa.agent.core.work.FailureClass.APP_STATE,failure.klass)
        assertTrue(failure.recoverable)
    }
    @Test fun typedRateLimitIsVisibleAndBoundedWithoutProviderBody() {
        val failure=TikTokCommunityObservation.failure("MODEL_DEFERRED","","RATE_LIMITED")!!
        assertTrue(failure.summary.contains("RATE_LIMITED"))
        assertEquals(5*60_000L,failure.retryAfterMs)
        assertFalse(TikTokCommunityObservation.failure("MODEL_DEFERRED","","secret-provider-body")!!.summary.contains("secret-provider-body"))
    }
    @Test fun boundedPreparationIsDeferredNotFakeSuccessOrBreakerFailure() {
        assertEquals(WorkStatus.SKIPPED,TikTokCommunityObservation.status("BUDGET_DEFERRED",""))
        val failure=TikTokCommunityObservation.failure("BUDGET_DEFERRED","")!!
        assertTrue(failure.recoverable)
        assertEquals(5*60_000L,failure.retryAfterMs)
    }
    @Test fun reserveFailureIsVisibleAndRetryableNotEmptySuccess() {
        assertEquals(WorkStatus.SKIPPED,TikTokCommunityObservation.status("RESERVE_FAILED",""))
        val failure=TikTokCommunityObservation.failure("RESERVE_FAILED","")!!
        assertTrue(failure.recoverable)
        assertEquals(5*60_000L,failure.retryAfterMs)
    }
    @Test fun unreadableFeedIsBlockedRatherThanSuccessfulEmptyDiscovery() {
        assertNotNull(TikTokCommunityObservation.blocker(0, "NO_RELEVANT_POST"))
    }
    @Test fun observedIrrelevantPostsAreLegitimateEmptyDiscovery() {
        assertNull(TikTokCommunityObservation.blocker(3, "NO_RELEVANT_POST"))
    }
    @Test fun priorityYieldIsNotAReadFailure() {
        assertNull(TikTokCommunityObservation.blocker(0, "YIELDED_TO_PRIORITY_WORK"))
    }
    @Test fun readOnlyAndPriorityYieldAreSkipsRatherThanCompletedInteractions() {
        assertEquals(WorkStatus.SKIPPED,TikTokCommunityObservation.status("NO_RELEVANT_POST",""))
        assertEquals(WorkStatus.SKIPPED,TikTokCommunityObservation.status("YIELDED_TO_PRIORITY_WORK",""))
        assertEquals(WorkStatus.FAILED,TikTokCommunityObservation.status("NO_RELEVANT_POST",
            TikTokCommunityObservation.blocker(0,"NO_RELEVANT_POST")!!))
        assertEquals(WorkStatus.SKIPPED,TikTokCommunityObservation.status("MODEL_DEFERRED",""))
        assertEquals(WorkStatus.DONE,TikTokCommunityObservation.status("VERIFIED",""))
        assertEquals(WorkStatus.FAILED,TikTokCommunityObservation.status("",""))
    }
}
