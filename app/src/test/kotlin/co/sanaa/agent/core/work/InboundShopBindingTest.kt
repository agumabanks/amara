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
class InboundShopBindingTest {
    @Test fun aReplyCannotMoveToAnotherShopAcrossRestart() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_work_queue.db")
        val item=WorkItem(dedupeKey="wa-inbound:test",domain=Domain.WHATSAPP,kind=WorkKind.WA_REPLY_INBOUND,
            payload=JSONObject().put("inbound",true),baseValueKes=1.0,urgencyHalfLifeHours=1.0,
            estimatedScreenSeconds=1,requires=emptySet(),riskTier=RiskTier.LOW)
        WorkQueue(c).use { q -> q.offer(item);assertTrue(q.bindInboundScope(item.dedupeKey,"shop1")) }
        WorkQueue(c).use { q ->
            assertFalse(q.bindInboundScope(item.dedupeKey,"shop2"))
            assertEquals("shop1",q.boundPayload(item.dedupeKey)!!.optString("shop_scope"))
            assertTrue(q.bindInboundScope(item.dedupeKey,"shop1"))
        }
    }
}
