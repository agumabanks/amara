package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.api.ModelGateway
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class ProviderWaitRecoveryTest {
    @Test fun providerWaitSurvivesReopenAndBlocksHistoricalAndRecentRecovery() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("amara_work_queue.db")
        val payload = JSONObject().put("inbound",true).put("shop_scope","shop")
            .put("conversation_identity","buyer").put("sender","Synthetic buyer")
            .put("review_reason","Reply model preparation failed: RATE_LIMITED; no send attempted")
        WorkQueue(context).use { q ->
            q.writableDatabase.execSQL("INSERT INTO work_items(dedupe_key,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,created_at,status) VALUES('wait','WHATSAPP','WA_REPLY_INBOUND',?,300,1,45,1000,'NEEDS_REVIEW')", arrayOf(payload.toString()))
            q.retainInboundPreparationWait("wait",600_000,1000)
            q.retainInboundPreparationWait("wait",60_000,2000)
        }
        WorkQueue(context).use { q ->
            val desk=UnfinishedWhatsAppRecovery(q)
            assertNull(desk.next("shop",3000))
            assertFalse(desk.resume("wait","shop",4000,{false},3000))
            assertEquals(0,q.recoverRecentInboundReviews({true},{false},3000))
            assertEquals("wait",desk.next("shop",601000)!!.key)
        }
    }
    @Test fun queueHonoursTenMinuteWaitAndHandsOffLongWait() {
        assertEquals(RecoveryDecision.Requeue(600_000),WorkExecutor.inboundRecovery(1,"rate limited",600_000))
        assertTrue(WorkExecutor.inboundRecovery(1,"rate limited",86_400_001) is RecoveryDecision.Escalate)
        assertTrue(WorkExecutor.inboundRecovery(3,"rate limited",600_000) is RecoveryDecision.Escalate)
    }
    @Test fun oversizedRetryHeaderCannotOverflowIntoEarlyRetry() {
        assertEquals(Long.MAX_VALUE,ModelGateway.parseRetryAfterSeconds(Long.MAX_VALUE.toString()))
        assertEquals(600_000L,ModelGateway.parseRetryAfterSeconds("600"))
        assertNull(ModelGateway.parseRetryAfterSeconds("-1"))
    }
}
