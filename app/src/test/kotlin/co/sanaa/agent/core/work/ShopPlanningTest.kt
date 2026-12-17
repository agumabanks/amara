package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.TerminalShopIdentity
import co.sanaa.agent.core.work.sources.TikTokWorkSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class ShopPlanningTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private fun item(kind:WorkKind, payload:JSONObject, key:String="planned") =
        WorkItem(key,Domain.WHATSAPP,kind,payload,1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=10)

    @Test fun noFallbackToAnotherShopOnMissingOrInvalidSession() {
        assertNull(ShopPlanning.select { error("signed out") })
        assertNull(ShopPlanning.select { "0:7" })
        assertNull(ShopPlanning.select { "Shop name" })
        assertEquals("2:7",ShopPlanning.select { "2:7" })
        assertTrue(runCatching { ShopPlanning.select { throw CancellationException() } }.exceptionOrNull() is CancellationException)
    }

    @Test fun groupAndPersonalStatusBindOnceAndNeverRetargetSavedContent() {
        for (p in listOf(JSONObject().put("group_target","A"),JSONObject().put("status_media",true))) {
            val template=item(WorkKind.WA_BROADCAST,p)
            val bound=ShopPlanning.admit(template,"1:2","1:2")!!
            assertFalse(p.has("shop_scope"))
            assertEquals("1:2",bound.payload.getString("shop_scope"))
            assertNull(ShopPlanning.admit(bound,"3:4","3:4"))
            assertNull(ShopPlanning.admit(template,"1:2","3:4"))
            assertNull(ShopPlanning.admit(template,null,"1:2"))
            assertNull(ShopPlanning.admit(template.copy(payload=p.put("ad",JSONObject())),"3:4","3:4"))
        }
        val recovery=item(WorkKind.WA_BROADCAST,JSONObject().put("read_only",true).put("group_target","A"))
        assertSame(recovery,ShopPlanning.admit(recovery,null,null))
    }

    @Test fun verifiedSwitchHoldsBothKindsOfShopBindingAndPreservesCustomerJobs() {
        context.deleteDatabase("amara_work_queue.db")
        val first=TerminalShopIdentity(1,2,"Same name",2000,"a")
        TerminalShopIdentity.acknowledgeScope(context, first)
        WorkQueue(context).use { q ->
            fun enqueue(k:WorkKind, key:String, field:String="shop_scope", scope:String="1:2") {
                val job=item(k,JSONObject().put(field,scope),key)
                assertNull(ShopPlanning.admit(job,"9:8","9:8"))
                q.offer(job)
            }
            enqueue(WorkKind.INSTAGRAM_PUBLISH,"ig")
            enqueue(WorkKind.TIKTOK_POST_PUBLISH,"tiktok-due-17","posting_shop")
            enqueue(WorkKind.YOUTUBE_SHORT_PUBLISH,"yt")
            enqueue(WorkKind.TIKTOK_STORY_PUBLISH,"story")
            q.offer(item(WorkKind.WA_REPLY_INBOUND,JSONObject().put("shop_scope","1:2"),"customer"))
            TerminalShopIdentity.acknowledgeScope(context,first.copy(sellerId=9,shopId=8))
            assertEquals("9:8",TerminalShopIdentity.observedScopeHint(context))
            assertEquals(listOf("customer"),q.allPending().map { it.dedupeKey })
            assertEquals("1:2",q.boundPayload("ig")!!.getString("shop_scope"))
            assertEquals("1:2",q.boundPayload("tiktok-due-17")!!.getString("posting_shop"))
            assertTrue(q.canAdvancePastTikTokHandoff("tiktok-due-17") { false })
            assertFalse(q.canAdvancePastTikTokHandoff("tiktok-due-17") { true })
        }
    }

    @Test fun noDailySlotClaimWhenCurrentShopIsUnavailable() = runBlocking {
        var claims=0
        val source=TikTokWorkSource(enabled={true},dailyMode={true},dailyPost={ claims++;null })
        val snapshot=WorldSnapshot(false,true,90,ThermalState.NORMAL,true,13,false,0,0,0,shopPlanningAvailable=false)
        source.propose(snapshot)
        assertEquals(0,claims)
        source.propose(snapshot.copy(shopPlanningAvailable=true))
        assertEquals(1,claims)
    }
}
