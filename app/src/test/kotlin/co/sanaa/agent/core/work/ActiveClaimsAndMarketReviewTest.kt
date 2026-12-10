package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.core.market.*
import co.sanaa.agent.core.work.sources.JijiWorkSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class ActiveClaimsAndMarketReviewTest {
    @Test fun expiredLeasesDoNotBlockOwnerSettingsButRemainInTheQueue() {
        val c=ApplicationProvider.getApplicationContext<Context>()
        c.deleteDatabase("amara_work_queue.db")
        WorkQueue(c).use{q->
            q.offer(WorkItem(dedupeKey="expired",domain=Domain.INTERNAL,kind=WorkKind.INTERNAL_HEALTH_CHECK,baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1))
            q.markInFlight("expired",-1)
            assertEquals(0,q.activeClaimCount())
            assertEquals(1,q.readableDatabase.rawQuery("SELECT COUNT(*) FROM work_items WHERE status='IN_FLIGHT'",null).use{it.moveToFirst();it.getInt(0)})
            q.markInFlight("expired",60_000)
            assertEquals(1,q.activeClaimCount())
        }
    }
    @Test fun catalogueReviewIsAvailableWithoutThirdPartyScrapersAndIsShopScoped()=runBlocking {
        val c=ApplicationProvider.getApplicationContext<Context>()
        MarketDatabase(c).use{db->
            val source=JijiWorkSource(JijiScraper(c,db,AccessibilityActions(c)),MarketAnalyzer(c,db),
                enabled={false},jumiaEnabled={false},reviewEnabled={true},shopScopeHint={"708:128"})
            val w=WorldSnapshot(false,true,100,ThermalState.NORMAL,true,10,false,0,0,0)
            val items=source.propose(w)
            assertEquals(listOf(WorkKind.MARKET_ANALYSIS),items.map{it.kind})
            assertTrue(items.single().dedupeKey.startsWith("market-analysis-708:128-"))
            assertTrue(source.propose(w.copy(ownerActive=true)).isEmpty())
            assertTrue(source.propose(w.copy(networkAvailable=false)).isEmpty())
            assertTrue(source.propose(w.copy(currentHour=23)).isEmpty())
        }
    }
}
