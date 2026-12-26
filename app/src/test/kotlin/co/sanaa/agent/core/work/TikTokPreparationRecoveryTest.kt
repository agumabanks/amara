package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class TikTokPreparationRecoveryTest {
    private fun item(attempt:Int=0)=WorkItem("tiktok-due-original",Domain.TIKTOK,WorkKind.TIKTOK_POST_PUBLISH,
        JSONObject().put("posting_account","@synthetic_shop").put("posting_shop","708:128"),
        1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=90,attempt=attempt)
    @Test fun transientEmptyIdentityKeepsTheSameOpportunityAndDoesNotConsumeTheBusinessTurn() {
        val c=ApplicationProvider.getApplicationContext<Context>()
        c.getSharedPreferences("business_activity_cycle",0).edit().clear().commit()
        val cycle=BusinessActivityCycle(c){19};cycle.enable()
        val result=TikTokPreparationRecovery.failure(item(),TikTokPreparationRecovery.UNREADABLE,false,1000)
        assertTrue(TikTokPreparationRecovery.retryable(result));assertEquals(60000L,result.failure!!.retryAfterMs)
        assertEquals("tiktok-due-original",result.item.dedupeKey)
        assertFalse(cycle.retireFailedOccurrence(result));cycle.outcome(result,1000)
        assertFalse(cycle.completedTurn(item(),2000))
    }
    @Test fun anyEffectDifferentAccountOrExpiredDeadlinePreventsAutomaticPreparationRetry() {
        val message=TikTokPreparationRecovery.UNREADABLE
        assertFalse(TikTokPreparationRecovery.retryable(TikTokPreparationRecovery.failure(item(),message,true,1000)))
        assertFalse(TikTokPreparationRecovery.retryable(TikTokPreparationRecovery.failure(item(),
            "TikTok account or shop does not match today's plan; no post dispatched",false,1000)))
        assertFalse(TikTokPreparationRecovery.retryable(TikTokPreparationRecovery.failure(item().copy(deadline=5000),message,false,1000)))
        assertFalse(TikTokPreparationRecovery.retryable(TikTokPreparationRecovery.failure(item(1).copy(deadline=91000),message,false,1000)))
        assertFalse(TikTokPreparationRecovery.retryable(TikTokPreparationRecovery.failure(item().copy(payload=JSONObject()),message,false,1000)))
    }
    @Test fun repeatedMissingIdentityStopsAfterTwoRetriesAndKeepsAnHonestFailure() {
        val retry=TikTokPreparationRecovery.failure(item(1),TikTokPreparationRecovery.UNREADABLE,false,1000)
        assertEquals(120000L,retry.failure!!.retryAfterMs)
        val final=TikTokPreparationRecovery.failure(item(2),TikTokPreparationRecovery.UNREADABLE,false,1000)
        assertEquals(WorkStatus.ESCALATED,final.status);assertFalse(final.failure!!.recoverable)
        assertFalse(TikTokPreparationRecovery.retryable(final))
    }
    @Test fun pendingPreparationRetainsQueueIdentityWithoutCreatingAnUploadOrReplacingContent() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_work_queue.db")
        WorkQueue(c).use {queue ->
            val original=item();assertEquals(WorkQueue.OfferResult.ACCEPTED,queue.offer(original))
            assertTrue(queue.markInFlight(original.dedupeKey))
            val result=TikTokPreparationRecovery.failure(original,TikTokPreparationRecovery.UNREADABLE,false,1000)
            assertTrue(result.failure!!.recoverable)
            queue.requeue(original.dedupeKey,System.currentTimeMillis()+60000,1)
            val retained=queue.allPending().single {it.dedupeKey==original.dedupeKey}
            assertEquals(1,retained.attempt)
            assertEquals(original.payload.toString(),retained.payload.toString())
        }
    }
}
