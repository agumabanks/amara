package co.sanaa.agent.core.promote

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.work.*
import co.sanaa.agent.core.work.sources.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class PromoteDiscoveryTest {
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val now=System.currentTimeMillis()
    private val snapshot=WorldSnapshot(false,true,90,ThermalState.NORMAL,true,11,false,0,0,0)
    private fun campaign()=PromoteCampaign("test","Example","product",startsAtMillis=now,
        durationMillis=3600000L,targetAdCount=1,shopScope="shop",
        targets=listOf(PromoteTarget(PromoteDestination.WHATSAPP_GROUPS,"group","device")))
    @Before fun reset() { context.deleteDatabase("amara_promote.db") }

    @Test fun idleAndPausedCampaignsDoNotCallTerminalAndExpiryStillSettles() = runBlocking {
        PromoteCampaignStore(context).use { store ->
            var clock=now
            val wa=PromoteCampaignSource(store,{error("identity")},{true},{error("groups")},
                shopScope={error("Terminal")},now={clock})
            val tt=PromoteTikTokCampaignSource(store,{error("identity")},{error("account")},enabled={true},now={clock})
            assertTrue(wa.propose(snapshot).isEmpty())
            assertTrue(store.save(campaign()))
            assertTrue(wa.propose(snapshot).isEmpty())
            assertTrue(store.setStatus("test",PromoteStatus.ACTIVE))
            assertTrue(tt.propose(snapshot).isEmpty())
            assertTrue(store.setStatus("test",PromoteStatus.PAUSED))
            assertTrue(wa.propose(snapshot).isEmpty())
            clock+=3600000
            assertTrue(wa.propose(snapshot).isEmpty())
            assertEquals(PromoteStatus.COMPLETED,store.campaign("test")!!.status)
            assertEquals(SlotOutcome.MISSED,store.slots("test").single().outcome)
        }
    }

    @Test fun activeSlotsRemainBoundToShopDeviceGroupAndClaim() = runBlocking {
        PromoteCampaignStore(context).use { store ->
            assertTrue(store.save(campaign()))
            assertTrue(store.setStatus("test",PromoteStatus.ACTIVE))
            var scope="other"
            val source=PromoteCampaignSource(store,{"device"},{true},{ listOf(GroupDestination("group","Example")) },
                shopScope={scope},now={now})
            assertTrue(source.propose(snapshot).isEmpty())
            scope="shop"
            assertEquals(WorkKind.WA_BROADCAST,source.propose(snapshot).single().kind)
            assertTrue(store.claim(PromoteSchedule.slots(store.campaign("test")!!).single(),now))
            assertTrue(source.propose(snapshot).isEmpty())
        }
    }
}
