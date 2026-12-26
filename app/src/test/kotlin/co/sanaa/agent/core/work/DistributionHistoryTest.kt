package co.sanaa.agent.core.work

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import co.sanaa.agent.core.*
import co.sanaa.agent.modules.FleetConversationLearning
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class DistributionHistoryTest {
    private val source=SideEffectTransaction("key",CapabilityIds.POST_WHATSAPP_MEDIA_STATUS,"status","hash",
        null,SideEffectState.UNCERTAIN,100,200,"verified=false; confidence=0.0")

    @Test fun archiveRequiresCompletedVerificationAndRetainsDuplicateProtection() {
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val archive=OwnerBacklogArchive(ctx)
        assertFalse(DistributionHistory.eligible(source.copy(state=SideEffectState.ACTING)))
        assertFalse(DistributionHistory.eligible(source.copy(evidence="Verifying post-state against the verification contract.")))
        assertFalse(DistributionHistory.eligible(source.copy(capability=CapabilityIds.REPLY_WHATSAPP)))
        assertFalse(DistributionHistory.eligible(source.copy(evidence="verified=false; confidence=0.0; orphan")))
        assertTrue(DistributionHistory.eligible(source))
        archive.retireObserved(listOf(source),300)
        assertTrue(archive.contains(source))
        assertTrue(archive.recorded(source))
        assertFalse(archive.contains(source.copy(updatedAt=301)))
        assertTrue(OwnerBacklogArchive.duplicates(source,source.capability,"status","hash"))
        assertEquals(SideEffectState.UNCERTAIN,source.state)
    }

    @Test fun fourPassesAndOldHistoryAreBounded() {
        var count=0
        repeat(5) {
            count=DistributionHistory.rounds(count,100,150+it.toLong())
            assertEquals(minOf(it+1,4),count)
        }
        assertEquals(4,DistributionHistory.rounds(0,100,86400100))
        assertEquals("2:3",DistributionHistory.scopeOf(JSONObject().put("posting_shop","2:3")))
    }

    @Test fun authenticatedHistoryIsCodedScopedAndNotReplayedAfterAcknowledgement() {
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        ctx.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        val shop=TerminalShopIdentity(2,3,"shop",Long.MAX_VALUE,"signed")
        val reports=listOf(HistorySignal("private key","wa_reply_inbound",1,5,"work_needs_review",false),
            HistorySignal("other key","a private operation",2,4,"receipt_review",true))
        AgentEventOutbox(ctx){ shop }.use {
            it.bindShop(shop.scope,1)
            assertEquals(0,it.enqueueHistory("8:9",reports))
            assertEquals(2,it.enqueueHistory(shop.scope,reports+reports))
            val events=it.pending()
            assertEquals(2,events.size)
            assertFalse(events.toString().contains("private"))
            assertEquals("learning.candidate",events.first().second.getString("event_type"))
            assertEquals("device_history",events.last().second.getJSONObject("facts").getString("trace_step"))
            assertEquals(4,events.first().second.getJSONObject("facts").getInt("retry_count"))
            it.acknowledge(events.map { row -> row.first })
        }
        AgentEventOutbox(ctx){ shop }.use {
            assertEquals(0,it.enqueueHistory(shop.scope,reports))
            assertEquals(0,it.pendingCount())
        }
    }

    @Test fun currentWorkReportsPrecedeHistoricalBackfill() {
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        ctx.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        val shop=TerminalShopIdentity(2,3,"shop",Long.MAX_VALUE,"signed")
        AgentEventOutbox(ctx){ shop }.use {
            it.bindShop(shop.scope,1)
            assertEquals(1,it.enqueueHistory(shop.scope,listOf(HistorySignal("id","wa_broadcast",1,4,"receipt_review",true))))
            val job=WorkItem("current",Domain.WHATSAPP,WorkKind.WA_BROADCAST,JSONObject(),
                baseValueKes=180.0,urgencyHalfLifeHours=8.0,estimatedScreenSeconds=80)
            assertTrue(it.enqueueOutcome(WorkResult(job,WorkStatus.DONE)))
            val batch=it.pending(1)
            assertEquals("work.outcome",batch.single().second.getString("event_type"))
            it.acknowledge(batch.map { row -> row.first })
            assertEquals("learning.candidate",it.pending().single().second.getString("event_type"))
        }
    }

    @Test fun serverAdviceExpiresAndOnlyAffectsTheSameBackendAndScope() {
        var now=1000L
        val cache=FleetConversationLearning(ApplicationProvider.getApplicationContext()) {now}
        cache.accept("2:3","A",JSONObject().put("schema_version",1).put("shop_scope","2:3")
            .put("ttl_seconds",30).put("signals",org.json.JSONArray()).put("slow_community_search",true))
        assertTrue(cache.slowSearch("2:3","A"))
        assertFalse(cache.slowSearch("2:4","A"))
        assertFalse(cache.slowSearch("2:3","B"))
        now+=30000
        assertFalse(cache.slowSearch("2:3","A"))
    }
}
