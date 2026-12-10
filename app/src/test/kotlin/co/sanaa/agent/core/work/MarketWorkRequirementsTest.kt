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
@Config(sdk=[28])
class MarketWorkRequirementsTest {
    private fun item(orders:Boolean=false)=WorkItem("market-test",Domain.INTERNAL,WorkKind.MARKET_ANALYSIS,
        payload=JSONObject().put("manager_orders",orders),baseValueKes=100.0,
        urgencyHalfLifeHours=12.0,estimatedScreenSeconds=0,requires=setOf(Capability.NETWORK))
    @Test fun catalogueAndOrderMonitoringAdmitRecoveryScreenBeforeRunning() {
        for(orders in listOf(false,true)) {
            val normalized=MarketWorkRequirements.normalize(item(orders))
            assertTrue(Capability.SCREEN in normalized.requires)
            assertTrue(Capability.NETWORK in normalized.requires)
            assertTrue(normalized.estimatedScreenSeconds>=30)
            assertEquals(normalized,MarketWorkRequirements.normalize(normalized))
        }
    }
    @Test fun legacyDurableRowsReceiveSameLeaseOnResume() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("amara_work_queue.db")
        WorkQueue(context).use { queue ->
            queue.offer(item())
            assertTrue(Capability.SCREEN in queue.peekBest(System.currentTimeMillis())!!.requires)
            assertTrue(queue.allPending().all { Capability.SCREEN in it.requires })
        }
    }
    @Test fun unrelatedInternalWorkNeverGainsScreenAuthority() {
        val other=item().copy(kind=WorkKind.INTERNAL_RECONCILIATION)
        assertEquals(other,MarketWorkRequirements.normalize(other))
    }
}
