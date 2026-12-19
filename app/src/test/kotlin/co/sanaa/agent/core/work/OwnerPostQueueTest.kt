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
@Config(sdk = [35])
class OwnerPostQueueTest {
    private fun item(key: String, payload: JSONObject = JSONObject(), attempt: Int = 0) = WorkItem(
        key, Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH, payload,
        baseValueKes = 100.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 120, attempt = attempt)

    @Test fun sessionLossParksWhatsAppWithoutInterruptingOtherChannels() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val guard = co.sanaa.agent.actions.WhatsAppSessionGuard
        val now = System.currentTimeMillis()
        WorkQueue(context).use { q ->
            regularWhatsAppKinds.forEach { kind ->
                q.offer(item(kind.name, JSONObject().put("inbound", kind == WorkKind.WA_REPLY_INBOUND))
                    .copy(domain = Domain.WHATSAPP, kind = kind, createdAt = now))
            }
            q.offer(item("coverage").copy(domain = Domain.WHATSAPP, kind = WorkKind.INTERNAL_HEALTH_CHECK, createdAt = now))
            assertTrue(q.hasPriorityIncomingReply(now))
            assertTrue(q.hasReadyCustomerOrPost(now))
            guard.latch(context)
            assertFalse(q.hasPriorityIncomingReply(now))
            assertFalse(q.hasReadyCustomerOrPost(now))
            assertNull(q.peekBest(now))
            q.offer(item("feed").copy(createdAt = now))
            assertEquals("feed", q.peekBest(now)?.dedupeKey)
            assertTrue(q.hasReadyCustomerOrPost(now))
            assertNull(q.peekBest(now, excludeKinds = setOf(WorkKind.TIKTOK_POST_PUBLISH)))
        }
        WorkQueue(context).use { q ->
            assertEquals("feed", q.peekBest(now)?.dedupeKey)
            assertEquals(regularWhatsAppKinds + WorkKind.INTERNAL_HEALTH_CHECK, q.allPending().filter { it.domain == Domain.WHATSAPP }.map { it.kind }.toSet())
        }
    }

    @Test fun scheduledRefreshPreservesOwnerRequestsPreparedMediaAndRetriesAcrossRestart() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WorkQueue(context).use { queue ->
            queue.offer(item("owner", JSONObject().put("owner_command", true)))
            queue.offer(item("prepared", JSONObject().put("listing_id", "42")))
            queue.offer(item("retry", attempt = 1))
            queue.offer(item("uploaded-ad", JSONObject().put("promote_campaign_id", "seller-boost")))
            queue.offer(item("routine-old"))
            queue.offer(item("routine-new"))
        }
        WorkQueue(context).use { queue ->
            val keys = queue.readableDatabase.rawQuery("SELECT dedupe_key FROM work_items WHERE status='PENDING'", null).use {
                buildSet { while (it.moveToNext()) add(it.getString(0)) }
            }
            assertEquals(setOf("owner", "prepared", "retry", "uploaded-ad", "routine-new"), keys)
            assertEquals(WorkQueue.OfferResult.DEDUPED, queue.offer(item("owner", JSONObject().put("owner_command", true))))
        }
    }
    @Test fun dueGroupPromotionGetsFairPublicationPriorityWhileRecoveryDoesNotReplaceAReply() {
        val context=ApplicationProvider.getApplicationContext<Context>();context.deleteDatabase("amara_work_queue.db")
        WorkQueue(context).use { q ->
            val now=System.currentTimeMillis()
            fun group(key:String,recovery:Boolean,at:Long)=WorkItem(key,Domain.WHATSAPP,WorkKind.WA_BROADCAST,
                JSONObject().put("group_id","approved-id").put("group_target","Approved group").put("recovery_check",recovery),
                240.0,urgencyHalfLifeHours=8.0,estimatedScreenSeconds=60,createdAt=at)
            q.offer(group("recovery",true,now-3000));q.offer(group("promotion",false,now-2000))
            q.offer(item("post").copy(createdAt=now-1000))
            assertEquals("promotion",q.peekBest(now,successRate={0.01})?.dedupeKey)
            q.offer(WorkItem("customer",Domain.WHATSAPP,WorkKind.WA_REPLY_INBOUND,JSONObject(),300.0,
                urgencyHalfLifeHours=1.0,estimatedScreenSeconds=30,createdAt=now))
            assertEquals("customer",q.peekBest(now,successRate={0.01})?.dedupeKey)
            q.writableDatabase.execSQL("UPDATE work_items SET status='COMPLETED' WHERE dedupe_key IN ('customer','promotion')")
            assertEquals("post",q.peekBest(now,successRate={0.01})?.dedupeKey)
        }
    }

    @Test fun manualGroupBatchRunsBeforeRoutinePostsButAfterCustomerRepliesAndExposesItsReceiptKey() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("amara_work_queue.db")
        WorkQueue(context).use { q ->
            val now=System.currentTimeMillis()
            q.offer(item("routine").copy(createdAt=now-3000))
            val batch=WorkItem("manual-group",Domain.WHATSAPP,WorkKind.WA_BROADCAST,
                JSONObject().put("group_id","approved").put("group_target","Approved group")
                    .put("owner_group_batch",true).put("owner_command",true).put("owner_always_on",true),
                100.0,urgencyHalfLifeHours=8.0,estimatedScreenSeconds=120,createdAt=now-2000)
            q.offer(batch)
            assertEquals(batch.dedupeKey,q.peekBest(now)?.dedupeKey)
            assertEquals(batch.dedupeKey to "PENDING",q.groupPromotionRequestDetails()["approved"])
            q.offer(WorkItem("customer",Domain.WHATSAPP,WorkKind.WA_REPLY_INBOUND,JSONObject().put("inbound",true),
                10.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=30,createdAt=now))
            assertEquals("customer",q.peekBest(now)?.dedupeKey)
            q.writableDatabase.execSQL("UPDATE work_items SET status='COMPLETED' WHERE dedupe_key IN ('customer','manual-group')")
            assertEquals("routine",q.peekBest(now)?.dedupeKey)
            assertEquals(batch.dedupeKey to "COMPLETED",q.groupPromotionRequestDetails()["approved"])
        }
    }

}
