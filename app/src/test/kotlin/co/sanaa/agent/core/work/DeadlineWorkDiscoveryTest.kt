package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.work.sources.TikTokWorkSource
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class DeadlineWorkDiscoveryTest {
    @Test fun incomingReplyAdmittedDuringProposalStopsNextSourceWithoutCancellingCurrentProposal() = runBlocking {
        context.deleteDatabase("amara_work_queue.db")
        WorkQueue(context).use { q ->
            var completedFirst = false
            val first = object : WorkSource {
                override val domain = Domain.TIKTOK
                override suspend fun propose(snapshot: WorldSnapshot) = emptyList<WorkItem>()
                override suspend fun proposeDeadlineWork(snapshot: WorldSnapshot): List<WorkItem> {
                    q.offer(WorkItem("synthetic-incoming", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
                        JSONObject().put("inbound", true), baseValueKes = 300.0,
                        urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 45))
                    completedFirst = true
                    return emptyList()
                }
            }
            val second = object : WorkSource {
                override val domain = Domain.TIKTOK
                override suspend fun propose(snapshot: WorldSnapshot) = emptyList<WorkItem>()
                override suspend fun proposeDeadlineWork(snapshot: WorldSnapshot): List<WorkItem> = error("Reply must run before another discovery source")
            }
            DeadlineWorkDiscovery.refresh(q, listOf(first, second), snapshot())
            assertTrue(completedFirst)
            assertTrue(q.sourceHealthBlockers().isEmpty())
            assertEquals("synthetic-incoming", q.peekBest(System.currentTimeMillis())?.dedupeKey)
            assertEquals(0, q.activeClaimCount())
        }
    }

    @Test fun futureReplyDoesNotSuppressDuePublicationDiscovery() = runBlocking {
        context.deleteDatabase("amara_work_queue.db")
        WorkQueue(context).use { q ->
            q.offer(WorkItem("future-reply", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
                JSONObject().put("inbound", true), baseValueKes = 300.0,
                urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 45))
            q.deferPending("future-reply", System.currentTimeMillis() + 60_000)
            var calls = 0
            val source = object : WorkSource {
                override val domain = Domain.TIKTOK
                override suspend fun propose(snapshot: WorldSnapshot) = emptyList<WorkItem>()
                override suspend fun proposeDeadlineWork(snapshot: WorldSnapshot): List<WorkItem> { calls++; return emptyList() }
            }
            DeadlineWorkDiscovery.refresh(q, listOf(source), snapshot())
            assertEquals(1, calls)
        }
    }
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private fun snapshot(owner: Boolean=false, quiet: Boolean=false)=WorldSnapshot(owner,true,80,ThermalState.NORMAL,true,8,quiet,0,0,0)
    @Test fun `slot becoming due during session is admitted once with original binding`()=runBlocking {
        context.deleteDatabase("amara_work_queue.db")
        context.getSharedPreferences("posting_schedule",Context.MODE_PRIVATE).edit().clear().commit()
        WorkQueue(context).use { q ->
            val midnight=LocalDate.of(2026,10,2).atStartOfDay(ZoneId.of("Africa/Kampala")).toInstant().toEpochMilli()
            val store=DailyPostingStore(context,q,midnight)
            val account=PostingAccount("tiktok","@shop","319:37")
            store.setTikTokHandle(account.handle);store.setMode("tiktok","daily");store.save(account,DailyPostingConfig.defaults("tiktok"))
            val plan=store.ensurePlan(account,midnight)
            val original=q.readableDatabase.rawQuery("SELECT slot_key,at FROM posting_slots WHERE plan_key=? ORDER BY at",arrayOf(plan)).use { c -> buildList { while(c.moveToNext())add(c.getString(0) to c.getLong(1)) } }
            val due=original.first().second
            var now=due-30_000L
            val source=TikTokWorkSource(enabled={true},dailyMode={true}, dailyPost={
                store.claim(account,now)?.let { slot -> WorkItem(slot.id,Domain.TIKTOK,WorkKind.TIKTOK_POST_PUBLISH,slot.bind(JSONObject()),250.0,
                    deadline=slot.at+120_000L,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=180) }
            })
            DeadlineWorkDiscovery.refresh(q,listOf(source),snapshot());assertTrue(q.allPending().isEmpty())
            now=due+20_000L
            DeadlineWorkDiscovery.refresh(q,listOf(source),snapshot())
            val admitted=q.allPending().single();assertEquals(original.first().first,admitted.dedupeKey)
            assertEquals(due,admitted.payload.getLong("scheduled_at"));assertEquals(account.shop,admitted.payload.getString("posting_shop"))
            DeadlineWorkDiscovery.refresh(q,listOf(source),snapshot());assertEquals(1,q.allPending().size)
            assertEquals(original,q.readableDatabase.rawQuery("SELECT slot_key,at FROM posting_slots WHERE plan_key=? ORDER BY at",arrayOf(plan)).use { c -> buildList { while(c.moveToNext())add(c.getString(0) to c.getLong(1)) } })
            assertTrue(q.evaluationSnapshot().toString().contains("PENDING"))
        }
    }
    @Test fun `owner use quiet hours and ordinary sources cannot be polled for screen work`()=runBlocking {
        context.deleteDatabase("amara_work_queue.db")
        WorkQueue(context).use { q ->
            var calls=0
            val source=object:WorkSource {
                override val domain=Domain.SOKO
                override suspend fun propose(snapshot:WorldSnapshot):List<WorkItem> { calls++;error("Ordinary source should not run") }
            }
            DeadlineWorkDiscovery.refresh(q,listOf(source),snapshot())
            assertEquals(0,calls)
            val posting=object:WorkSource {
                override val domain=Domain.TIKTOK
                override suspend fun propose(snapshot:WorldSnapshot)=emptyList<WorkItem>()
                override suspend fun proposeDeadlineWork(snapshot:WorldSnapshot):List<WorkItem> { calls++;return emptyList() }
            }
            DeadlineWorkDiscovery.refresh(q,listOf(posting),snapshot(owner=true))
            DeadlineWorkDiscovery.refresh(q,listOf(posting),snapshot(quiet=true))
            assertEquals(0,calls);assertTrue(q.allPending().isEmpty())
        }
    }
    @Test fun fixedOpportunityBecomingDueWithinSessionKeepsExactKeyAndAccount()=runBlocking {
        context.deleteDatabase("amara_work_queue.db")
        WorkQueue(context).use { q ->
            val originalDue=System.currentTimeMillis()-1000
            val source=TikTokWorkSource(enabled={true},commentsEnabled={false},nextPostAt={originalDue},
                fixedPayload={JSONObject().put("posting_account","@shop").put("posting_shop","708:128")})
            DeadlineWorkDiscovery.refresh(q,listOf(source),snapshot())
            DeadlineWorkDiscovery.refresh(q,listOf(source),snapshot())
            val item=q.allPending().single()
            assertEquals("tiktok-due-$originalDue",item.dedupeKey)
            assertEquals("@shop",item.payload.getString("posting_account"))
            assertEquals("708:128",item.payload.getString("posting_shop"))
            assertFalse(item.payload.has("daily_slot"))
        }
    }
    @Test fun duePostingWhileOwnerIsActiveBecomesPendingOnceWithoutPollingOrdinarySources()=runBlocking {
        context.deleteDatabase("amara_work_queue.db")
        WorkQueue(context).use { q ->
            val due=System.currentTimeMillis()-1000
            val posting=TikTokWorkSource(enabled={true},commentsEnabled={false},nextPostAt={due},
                fixedPayload={JSONObject().put("posting_account","@shop").put("posting_shop","708:128")})
            val ordinary=object:WorkSource {
                override val domain=Domain.SOKO
                override suspend fun propose(snapshot:WorldSnapshot):List<WorkItem> = error("Owner notice cannot run ordinary source")
            }
            DeadlineWorkDiscovery.refreshForOwnerNotice(q,listOf(ordinary,posting),snapshot(owner=true))
            DeadlineWorkDiscovery.refreshForOwnerNotice(q,listOf(ordinary,posting),snapshot(owner=true))
            val item=q.allPending().single()
            assertEquals("tiktok-due-$due",item.dedupeKey)
            assertEquals("@shop",item.payload.getString("posting_account"))
            assertEquals("708:128",item.payload.getString("posting_shop"))
            assertEquals(0,q.activeClaimCount(System.currentTimeMillis()))
            assertEquals(0,item.attempt)
            assertEquals("PENDING",q.readableDatabase.rawQuery("SELECT status FROM work_items WHERE dedupe_key=?",arrayOf(item.dedupeKey)).use { it.moveToFirst();it.getString(0) })
        }
    }

}
