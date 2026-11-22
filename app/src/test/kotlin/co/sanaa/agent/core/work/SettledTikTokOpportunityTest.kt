package co.sanaa.agent.core.work
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class SettledTikTokOpportunityTest {
 @Test fun onlyTerminalTikTokQueueRowsAdvancePastDeduplication() {
  WorkQueue(RuntimeEnvironment.getApplication()).use { q ->
   for(status in listOf("PENDING","IN_FLIGHT","NEEDS_REVIEW","COMPLETED","OWNER_CLOSED")) {
    val key="tiktok-due-$status"
    q.writableDatabase.execSQL("INSERT INTO work_items(dedupe_key,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,created_at,status) VALUES(?, 'TIKTOK','TIKTOK_POST_PUBLISH','{}',1,1,1,1,?)",arrayOf(key,status))
    assertEquals(status in listOf("COMPLETED","OWNER_CLOSED"),q.isSettledTikTokOpportunity(key))
   }
   assertFalse(q.isSettledTikTokOpportunity("tiktok-due-missing"))
  }
 }
 @Test fun onlyAnUnsentPriorityHandoffCanAdvanceWithoutChangingTheReview() {
  WorkQueue(RuntimeEnvironment.getApplication()).use { queue ->
   val key = "tiktok-due-1795364000000"
   val item = WorkItem(key, Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH, org.json.JSONObject(), 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 120)
   queue.offer(item)
   queue.requireReview(item, "Unconfirmed external effect")
   assertFalse(queue.canAdvancePastTikTokHandoff(key) { false })
   queue.requireReview(item, IncomingReplyCheckpoint.REVIEW_REASON)
   assertFalse(queue.canAdvancePastTikTokHandoff(key) { it == key })
   assertTrue(queue.canAdvancePastTikTokHandoff(key) { false })
   assertFalse(queue.isSettledTikTokOpportunity(key))
   assertTrue(queue.allPending().none { it.dedupeKey == key })
  }
 }
 @Test fun fixedOpportunityCanBlockAtMostFourLaterSlotsBeforeSchedulingTheFifth() = kotlinx.coroutines.runBlocking {
  val context = RuntimeEnvironment.getApplication()
  val now = System.currentTimeMillis()
  val interval = 19L
  val step = interval * 60_000
  val due = now - step * 4
  context.getSharedPreferences("tiktok_cadence", android.content.Context.MODE_PRIVATE).edit()
   .putLong("interval", interval).putLong("due", due).commit()
  val key = "tiktok-due-$due"
  WorkQueue(context).use { queue ->
   val cadence = TikTokCadence(context)
   val source = co.sanaa.agent.core.work.sources.TikTokWorkSource(
    enabled = { true }, intervalMinutes = { interval }, commentsEnabled = { false },
    nextPostAt = { cadence.dueAt(interval) },
    ownerClosed = { queue.expireFixedTikTokOpportunity(it, interval, now) { false } },
    skipOwnerClosedOpportunity = { held, minutes -> cadence.skipOwnerClosedOpportunity(held, minutes, now) },
   )
   val world = WorldSnapshot(false, true, 80, ThermalState.NORMAL, true, 12, false, 0, 0, 0)
   val old = WorkItem(key, Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH,
    org.json.JSONObject().put("listing_id", "original-offering"), 1.0,
    deadline = due + step * 4, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 120, createdAt = due)
   assertEquals(WorkQueue.OfferResult.ACCEPTED, queue.offer(old))
   assertFalse(queue.expireFixedTikTokOpportunity(key, interval, now - 1) { false })
   queue.expireStale(now + 1)
   assertEquals("original-offering", queue.boundPayload(key)?.optString("listing_id"))
   assertTrue(source.propose(world).isEmpty())
   assertEquals(due + step * 5, cadence.dueAt(interval, now))
   assertEquals(WorkQueue.OfferResult.DEDUPED, queue.offer(old))
   assertTrue(queue.allPending().none { it.dedupeKey == key })
   assertEquals("original-offering", queue.boundPayload(key)?.optString("listing_id"))
  }
 }
 @Test fun expiredOpportunityWithLiveLeaseOrUnsettledReceiptStaysInRecovery() {
  val now = System.currentTimeMillis()
  val key = "tiktok-due-${now - 3600000}"
  val item = WorkItem(key, Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH, baseValueKes = 1.0,
   urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 120)
  WorkQueue(RuntimeEnvironment.getApplication()).use { queue ->
   assertFalse(queue.expireFixedTikTokOpportunity(key, 10, now) { true })
   queue.offer(item)
   assertTrue(queue.markInFlight(key, leaseMs = 30_000))
   assertFalse(queue.expireFixedTikTokOpportunity(key, 10, now) { false })
   val afterLease = now + 60_000
   assertFalse(queue.expireFixedTikTokOpportunity(key, 10, afterLease) { true })
   assertTrue(queue.expireFixedTikTokOpportunity(key, 10, afterLease) { false })
  }
 }
 @Test fun unrelatedCompletedWorkCannotSettlePostingAndRestartDoesNotReplay() = kotlinx.coroutines.runBlocking {
  val context=RuntimeEnvironment.getApplication()
  context.getSharedPreferences("tiktok_cadence",android.content.Context.MODE_PRIVATE).edit().clear().commit()
  val now=System.currentTimeMillis(); val cadence=TikTokCadence(context)
  val due=cadence.dueAt(19,now-3*86_400_000L)
  WorkQueue(context).use { q ->
   fun insert(key:String,kind:String) = q.writableDatabase.execSQL("INSERT INTO work_items(dedupe_key,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,created_at,status) VALUES(?, 'TIKTOK',?,'{}',1,1,1,1,'COMPLETED')",arrayOf(key,kind))
   insert("tiktok-due-wrong-kind","TIKTOK_COMMENT_REPLY")
   insert("manual-post","TIKTOK_POST_PUBLISH")
   assertFalse(q.isSettledTikTokOpportunity("tiktok-due-wrong-kind"))
   assertFalse(q.isSettledTikTokOpportunity("manual-post"))
   insert("tiktok-due-$due","TIKTOK_POST_PUBLISH")
   fun source()=co.sanaa.agent.core.work.sources.TikTokWorkSource(enabled={true},commentsEnabled={false},
     nextPostAt={TikTokCadence(context).dueAt(19)},ownerClosed={q.isSettledTikTokOpportunity(it)},
     skipOwnerClosedOpportunity={key,interval->TikTokCadence(context).skipOwnerClosedOpportunity(key,interval)}, intervalMinutes={19})
   val world=WorldSnapshot(false,true,80,ThermalState.NORMAL,true,12,false,0,0,0)
   assertTrue(source().proposeDeadlineWork(world).isEmpty())
   val next=TikTokCadence(context).dueAt(19)
   assertTrue(next >= now+19*60_000L)
   repeat(10) { assertTrue(source().proposeDeadlineWork(world).isEmpty()) }
   assertEquals(next,TikTokCadence(context).dueAt(19))
   assertTrue(q.isSettledTikTokOpportunity("tiktok-due-$due"))
  }
 }

}
