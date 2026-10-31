package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import co.sanaa.agent.core.work.WorkQueue.OfferResult
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class TikTokManualCheckRetentionTest {
    private lateinit var context: Context
    @Before fun setUp() {
        context=ApplicationProvider.getApplicationContext()
        context.deleteDatabase("amara_work_queue.db")
    }
    private fun item(key:String,payload:JSONObject=JSONObject(),kind:WorkKind=WorkKind.TIKTOK_COMMENT_REPLY)=
        WorkItem(key,Domain.TIKTOK,kind,payload,baseValueKes=100.0,
            urgencyHalfLifeHours=1.0,estimatedScreenSeconds=90,
            requires=setOf(Capability.SCREEN,Capability.NETWORK))
    private fun manual()=item("owner-social-discovery-check:2026-10-01",
        JSONObject().put("manual_social_check",true).put("owner_always_on",true))

    @Test fun explicitProofPrecedesPromotionsButCustomerRepliesStillWin() {
        WorkQueue(context).use { q ->
            val proof=item("owner-community-proof:123",JSONObject().put("manual_social_check",true).put("owner_always_on",true))
            q.offer(item("post",kind=WorkKind.TIKTOK_POST_PUBLISH));q.offer(proof)
            assertEquals(proof.dedupeKey,q.peekBest(System.currentTimeMillis())?.dedupeKey)
            q.offer(item("customer",kind=WorkKind.WA_REPLY_INBOUND))
            assertEquals("customer",q.peekBest(System.currentTimeMillis())?.dedupeKey)
        }
    }

    @Test fun scheduledDiscoveryCannotDeleteTheAcceptedManualCheck() {
        WorkQueue(context).use { q ->
            val requested=manual()
            assertEquals(OfferResult.ACCEPTED,q.offer(requested))
            q.offer(item("routine-1"));q.offer(item("routine-2"))
            assertEquals(setOf(requested.dedupeKey,"routine-2"),q.allPending().map { it.dedupeKey }.toSet())
            assertEquals(0,q.compactPendingBacklog())
            assertTrue(q.allPending().any { it.dedupeKey==requested.dedupeKey })
        }
    }
    @Test fun requestedCheckSurvivesRestartAndExactReplayIsDeduped() {
        val requested=manual()
        WorkQueue(context).use { assertEquals(OfferResult.ACCEPTED,it.offer(requested)) }
        WorkQueue(context).use { q ->
            assertEquals(OfferResult.DEDUPED,q.offer(requested))
            q.offer(item("fresh-periodic"))
            assertEquals(1,q.allPending().count { it.dedupeKey==requested.dedupeKey })
        }
    }
    @Test fun exactNotificationRepliesRemainDistinctFromManualAndRoutineDiscovery() {
        WorkQueue(context).use { q ->
            q.offer(manual())
            q.offer(item("notice-1",JSONObject().put("notification_id","1")))
            q.offer(item("notice-2",JSONObject().put("notification_id","2")))
            q.offer(item("routine-1"));q.offer(item("routine-2"))
            assertEquals(setOf(manual().dedupeKey,"notice-1","notice-2","routine-2"),q.allPending().map { it.dedupeKey }.toSet())
        }
    }
    @Test fun retentionMarkerDoesNotGiveTheHeatOverrideOfAnOwnerCommand() {
        val requested=manual()
        assertFalse(requested.payload.optBoolean("owner_command"))
        assertFalse(requested.payload.optBoolean("owner_canary"))
        val hot=WorldSnapshot(false,true,100,ThermalState.HOT,true,12,false,0,0,0)
        assertTrue(AmaraWorkLoop.shouldStopForDeviceHealth(hot,requested))
        assertTrue(AmaraWorkLoop.shouldStopForDeviceHealth(hot.copy(batteryPercent=15),requested))
        assertFalse(hot.copy(quietHours=true).canSendExternal)
    }
    @Test fun socialMarkerCannotExemptMarketWorkFromRoutineCoalescing() {
        WorkQueue(context).use { q ->
            q.offer(item("old-market",JSONObject().put("manual_social_check",true),WorkKind.MARKET_ANALYSIS))
            q.offer(item("new-market",kind=WorkKind.MARKET_ANALYSIS))
            assertEquals(listOf("new-market"),q.allPending().map { it.dedupeKey })
        }
    }
}
