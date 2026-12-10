package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class TikTokCommunityDeferralTest {
    private fun item()=WorkItem("tiktok-community:synthetic:2",Domain.TIKTOK,WorkKind.TIKTOK_COMMENT_REPLY,
        JSONObject().put("community_post","synthetic").put("community_step",2),
        240.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=90,attempt=2)
    private fun result(outcome:String="YIELDED_TO_PRIORITY_WORK",attempted:Any=false)=WorkResult(item(),WorkStatus.SKIPPED,
        outcomeFacts=listOf(JSONObject().put("interaction_outcome",outcome).put("publication_attempted",attempted).toString()))

    @Test fun priorityYieldRetainsOriginalTaskWithoutUsingItsCommunityTurn() {
        val c=ApplicationProvider.getApplicationContext<Context>()
        c.deleteDatabase("amara_work_queue.db")
        c.getSharedPreferences("business_activity_cycle",0).edit().clear().commit()
        val cycle=BusinessActivityCycle(c){19};cycle.enable()
        val result=result();assertTrue(TikTokCommunityDeferral.valid(result))
        WorkQueue(c).use { queue ->
            queue.offer(result.item);assertTrue(queue.markInFlight(result.item.dedupeKey))
            val now=System.currentTimeMillis()
            queue.requeue(result.item.dedupeKey,now+TikTokCommunityDeferral.DELAY_MS,result.item.attempt)
            cycle.outcome(result,now)
            val pending=queue.allPending().single()
            assertEquals(result.item.dedupeKey,pending.dedupeKey)
            assertEquals(2,pending.attempt)
            assertEquals(result.item.payload.toString(),pending.payload.toString())
            assertNull(queue.peekBest(now))
            assertFalse(BusinessActivityCycle(c){19}.completedTurn(pending,now))
        }
    }
    @Test fun missingEvidenceAndPossiblePublicationNeverBecomeAutomaticRetries() {
        assertFalse(TikTokCommunityDeferral.valid(result("UNCERTAIN")))
        assertFalse(TikTokCommunityDeferral.valid(result("VERIFIED")))
        assertFalse(TikTokCommunityDeferral.valid(result(attempted=true)))
        assertFalse(TikTokCommunityDeferral.valid(result(attempted="false")))
        assertFalse(TikTokCommunityDeferral.valid(result().copy(outcomeFacts=listOf("{}"))))
        assertFalse(TikTokCommunityDeferral.valid(result().copy(failure=FailureInfo(FailureClass.UNKNOWN,"uncertain",false))))
        assertFalse(TikTokCommunityDeferral.valid(result().copy(item=item().copy(kind=WorkKind.WA_REPLY_INBOUND))))
        assertFalse(TikTokCommunityDeferral.valid(result().copy(item=item().copy(payload=JSONObject().put("notification_id","notification")))))
    }
}
