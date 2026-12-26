package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk = [28])
class BackloggedReplyPromotionTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    @Before fun reset() {
        context.deleteDatabase("amara_work_queue.db")
        context.deleteDatabase("amara_whatsapp_intake.db")
    }
    private fun reply(key: String) = WorkItem(key, Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
        JSONObject().put("inbound",true).put("trusted_whatsapp_notification",true)
            .put("conversation_identity","synthetic-origin").put("shop_scope","synthetic-shop")
            .put("message","Synthetic unresolved inquiry"),
        baseValueKes=300.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=45)
    private fun group(key: String="due-group", readOnly: Boolean=false) = WorkItem(key, Domain.WHATSAPP, WorkKind.WA_BROADCAST,
        JSONObject().put("group_id","synthetic-group").put("group_target","Synthetic permitted group")
            .put("read_only",readOnly).put("recovery_check",readOnly).put("message","Frozen synthetic offer"),
        baseValueKes=240.0,urgencyHalfLifeHours=8.0,estimatedScreenSeconds=60)
    private fun age(queue:WorkQueue,key:String,at:Long) {
        queue.writableDatabase.execSQL("UPDATE work_items SET created_at=? WHERE dedupe_key=?",arrayOf<Any>(at,key))
    }
    private fun rows(queue:WorkQueue):List<List<String?>> = queue.readableDatabase.rawQuery(
        "SELECT dedupe_key,status,payload,attempt,created_at,not_before,in_flight_until FROM work_items ORDER BY dedupe_key",null
    ).use {c->buildList {while(c.moveToNext())add((0 until c.columnCount).map {if(c.isNull(it)) null else c.getString(it)})}}

    @Test fun freshCustomerWinsThenDueGroupProgressesWithoutSettlingOlderInquiry() {
        WorkQueue(context).use {q->
            val now=System.currentTimeMillis();val old=reply("old");val fresh=reply("fresh");val ad=group()
            listOf(old,fresh,ad).forEach(q::offer);age(q,old.dedupeKey,now-6*3_600_000L)
            assertEquals(fresh.dedupeKey,q.peekBest(now)?.dedupeKey)
            q.complete(fresh.dedupeKey)
            val before=rows(q)
            assertTrue(q.hasReadyIncomingReply(now));assertFalse(q.hasPriorityIncomingReply(now))
            assertEquals(ad.dedupeKey,q.peekBest(now)?.dedupeKey)
            assertNull(IncomingReplyCheckpoint.yield(ad,q) {false})
            assertEquals(before,rows(q))
            q.complete(ad.dedupeKey)
            assertEquals(old.dedupeKey,q.peekBest(now)?.dedupeKey)
        }
    }
    @Test fun newlyArrivingCustomerInterruptsTheSameClaimedGroupButOldBacklogDoesNot() {
        WorkQueue(context).use {q->
            val now=System.currentTimeMillis();val old=reply("old");val ad=group()
            q.offer(old);age(q,old.dedupeKey,now-3_600_000L);q.offer(ad);assertTrue(q.markInFlight(ad.dedupeKey))
            assertNull(IncomingReplyCheckpoint.yield(ad,q) {false})
            q.offer(reply("fresh"))
            val handoff=requireNotNull(IncomingReplyCheckpoint.yield(ad,q) {false})
            assertTrue(q.releaseForIncomingReply(handoff) {false})
            assertEquals(ad.payload.toString(),q.boundPayload(ad.dedupeKey).toString())
            assertEquals("fresh",q.peekBest(System.currentTimeMillis())?.dedupeKey)
            assertNull(IncomingReplyCheckpoint.yield(ad,q) {true})
        }
    }
    @Test fun originalDeliveryChecksCanProgressWithoutRearmingAnUncertainEffect() {
        WorkQueue(context).use {q->
            val now=System.currentTimeMillis();val old=reply("old");val check=group("original-delivery-check",true)
            q.offer(old);age(q,old.dedupeKey,now-3_600_000L);q.offer(check)
            val before=rows(q)
            val selected=requireNotNull(q.peekBest(now))
            assertEquals(check.dedupeKey,selected.dedupeKey)
            assertTrue(selected.payload.getBoolean("read_only"));assertTrue(selected.payload.getBoolean("recovery_check"))
            assertEquals(before,rows(q));assertNull(IncomingReplyCheckpoint.yield(check,q) {false})
        }
    }
    @Test fun fiftyRestoredOldInquiriesCannotHideDueGroupOrFreshCustomerAtSqlLimit() {
        WorkQueue(context).use {q->
            val now=System.currentTimeMillis();val old=reply("old-template");val ad=group()
            q.offer(ad);q.offer(old);age(q,old.dedupeKey,now-3_600_000L)
            repeat(55) {i->q.writableDatabase.execSQL("""INSERT INTO work_items
                (dedupe_key,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,requires,risk_tier,created_at,status)
                SELECT ?,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,requires,risk_tier,created_at,'PENDING'
                FROM work_items WHERE dedupe_key='old-template'""",arrayOf("restored-old-$i"))}
            assertEquals(ad.dedupeKey,q.peekBest(now)?.dedupeKey)
            // Simulate an already-admitted fresh notification after a restored queue.
            q.writableDatabase.execSQL("""INSERT INTO work_items
                (dedupe_key,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,requires,risk_tier,created_at,status)
                SELECT 'fresh',domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,requires,risk_tier,?,'PENDING'
                FROM work_items WHERE dedupe_key='old-template'""",arrayOf(now))
            assertTrue(q.hasPriorityIncomingReply(now));assertEquals("fresh",q.peekBest(now)?.dedupeKey)
            assertEquals(58,rows(q).size)
        }
    }
    @Test fun tenMinutePriorityBoundaryAndDeferralsAgreeAcrossSelectionAndCheckpoint() {
        WorkQueue(context).use {q->
            val now=System.currentTimeMillis();val customer=reply("customer");val ad=group()
            q.offer(customer);q.offer(ad)
            age(q,customer.dedupeKey,now-WorkQueue.INCOMING_PRIORITY_MILLIS)
            assertTrue(q.hasPriorityIncomingReply(now));assertEquals(customer.dedupeKey,q.peekBest(now)?.dedupeKey)
            age(q,customer.dedupeKey,now-WorkQueue.INCOMING_PRIORITY_MILLIS-1)
            assertFalse(q.hasPriorityIncomingReply(now));assertEquals(ad.dedupeKey,q.peekBest(now)?.dedupeKey)
            age(q,customer.dedupeKey,now);q.deferPending(customer.dedupeKey,now+60_000)
            assertFalse(q.hasPriorityIncomingReply(now));assertEquals(ad.dedupeKey,q.peekBest(now)?.dedupeKey)
        }
    }
    @Test fun chatPausePreservesStatusGroupAndManagerJobsAcrossRestart() {
        val config = co.sanaa.agent.core.SecureConfig(context, useEncryptedPrefs = false).apply {
            whatsAppAutomationEnabled = false
            whatsAppInboundEnabled = true
            whatsAppFollowUpsEnabled = true
            whatsAppStatusEnabled = true
            whatsAppGroupsEnabled = true
        }
        WorkQueue(context).use { q ->
            q.offer(group())
            q.offer(group("status").copy(payload = JSONObject().put("status_media", true)))
            q.offer(reply("customer"))
            q.offer(reply("follow").copy(kind = WorkKind.WA_FOLLOWUP, payload = JSONObject()))
            q.offer(reply("manager").copy(payload = JSONObject().put("manager_report", true)))
            assertEquals(2, q.cancelPausedChats(config))
        }
        WorkQueue(context).use { q ->
            assertEquals(0, q.cancelPausedChats(config))
            assertEquals(setOf("due-group", "status", "manager"), q.allPending().map { it.dedupeKey }.toSet())
            assertTrue(config.whatsAppStatusEnabled && config.whatsAppGroupsEnabled)
        }
    }

    @Test fun scheduledStatusAndGroupsShareOldestDueOrderBehindFreshCustomers() {
        WorkQueue(context).use { q ->
            val now = System.currentTimeMillis()
            val status = group("status").copy(payload = JSONObject().put("status_media", true))
            listOf(reply("old"), group(), status).forEach(q::offer)
            age(q, "old", now - 3_600_000L)
            age(q, "status", now - 60_000L)
            assertEquals("status", q.peekBest(now)?.dedupeKey)
            assertFalse(IncomingReplyCheckpoint.waitingCustomer(status, q))
            assertNull(IncomingReplyCheckpoint.yield(status, q) { false })
            q.offer(reply("new"))
            assertEquals("new", q.peekBest(now)?.dedupeKey)
            assertTrue(IncomingReplyCheckpoint.waitingCustomer(status, q))
            assertNotNull(IncomingReplyCheckpoint.yield(status, q) { false })
            q.complete("new")
            q.complete("status")
            assertEquals("due-group", q.peekBest(now)?.dedupeKey)
            assertNotNull(q.boundPayload("old"))
        }
    }

    @Test fun oldCustomerStillPrecedesOptionalResearchAndReviewIsNeverReleased() {
        WorkQueue(context).use {q->
            val now=System.currentTimeMillis();val old=reply("old");val held=reply("held")
            val research=WorkItem("research",Domain.INTERNAL,WorkKind.INTERNAL_RECONCILIATION,
                baseValueKes=1_000_000.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
            q.offer(old);q.offer(held);q.offer(research);age(q,old.dedupeKey,now-3_600_000L)
            q.requireReview(held,"Synthetic uncertain delivery; inspect original effect")
            val before=rows(q)
            assertEquals(old.dedupeKey,q.peekBest(now)?.dedupeKey)
            assertEquals(before,rows(q));assertEquals(WorkQueue.OfferResult.DEDUPED,q.offer(held))
        }
    }
    @Test fun nonGroupPublicationKeepsExistingReplyFirstBehaviour() {
        WorkQueue(context).use {q->
            val now=System.currentTimeMillis();val old=reply("old")
            val post=WorkItem("feed",Domain.TIKTOK,WorkKind.TIKTOK_POST_PUBLISH,
                baseValueKes=250.0,urgencyHalfLifeHours=8.0,estimatedScreenSeconds=120)
            q.offer(old);age(q,old.dedupeKey,now-3_600_000L);q.offer(post)
            assertEquals(old.dedupeKey,q.peekBest(now)?.dedupeKey)
            assertTrue(IncomingReplyCheckpoint.valid(requireNotNull(IncomingReplyCheckpoint.yield(post,q) {false})))
        }
    }

    @Test fun recoveryNeverDisplacesARealGroupPromotionOrOtherReadyPublication() {
        WorkQueue(context).use {q->
            val now=System.currentTimeMillis();val old=reply("old")
            val recovery=group("recovery",true);val promotion=group("promotion")
            val post=WorkItem("feed",Domain.TIKTOK,WorkKind.TIKTOK_POST_PUBLISH,
                baseValueKes=250.0,urgencyHalfLifeHours=8.0,estimatedScreenSeconds=120)
            q.offer(old);age(q,old.dedupeKey,now-3_600_000L)
            q.offer(recovery);q.offer(promotion);q.offer(post)
            assertEquals(promotion.dedupeKey,q.peekBest(now)?.dedupeKey)
            q.complete(promotion.dedupeKey)
            // Other lanes retain their reply-first rule; a recovery check must
            // not steal either the customer's turn or the following feed post.
            assertEquals(old.dedupeKey,q.peekBest(now)?.dedupeKey)
            q.complete(old.dedupeKey)
            assertEquals(post.dedupeKey,q.peekBest(now)?.dedupeKey)
            q.complete(post.dedupeKey)
            assertEquals(recovery.dedupeKey,q.peekBest(now)?.dedupeKey)
        }
    }

    @Test fun noReplyBacklogRetainsTheOriginalOldestPublicationOrder() {
        WorkQueue(context).use {q->
            val now=System.currentTimeMillis();val promotion=group("promotion")
            val post=WorkItem("feed",Domain.TIKTOK,WorkKind.TIKTOK_POST_PUBLISH,
                baseValueKes=250.0,urgencyHalfLifeHours=8.0,estimatedScreenSeconds=120)
            q.offer(post);age(q,post.dedupeKey,now-30_000L);q.offer(promotion)
            assertEquals(post.dedupeKey,q.peekBest(now)?.dedupeKey)
            q.complete(post.dedupeKey)
            assertEquals(promotion.dedupeKey,q.peekBest(now)?.dedupeKey)
        }
    }

}
