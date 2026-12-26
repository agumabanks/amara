package co.sanaa.agent.core.work

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class TikTokCommunityWorkTest {
    @Test fun sessionPreservesPublicationContextAndOriginalDeadline() {
        val context=org.json.JSONObject().put("listing_id","original-stamp").put("caption","Original published content").put("posting_account","@shop")
        var item=TikTokCommunityWork.from("post-42",startedAt=1000,context=context)!!
        val keys=mutableSetOf(item.dedupeKey)
        repeat(TikTokCommunityWork.MAX_STEPS-1) { item=TikTokCommunityWork.next(item)!!;keys.add(item.dedupeKey);assertEquals(1501000L,item.deadline) }
        assertEquals(context.toString(),item.payload.getJSONObject("community_context").toString())
        assertEquals(TikTokCommunityWork.MAX_STEPS,keys.size);assertNull(TikTokCommunityWork.next(item))
    }
    @Test fun unrelatedSocialWorkCannotSpawnSession() {
        assertNull(TikTokCommunityWork.from(""))
        val item=WorkItem("routine",Domain.TIKTOK,WorkKind.TIKTOK_COMMENT_REPLY,baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
        assertNull(TikTokCommunityWork.next(item))
    }
    @Test fun routineScansDoNotDeleteCustomerCommentsOrCommunitySteps() {
        val c=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        c.deleteDatabase("amara_work_queue.db")
        val queue=WorkQueue(c)
        try {
            val community=TikTokCommunityWork.from("post")!!
            val customer=community.copy(dedupeKey="notification-1",payload=org.json.JSONObject().put("notification_id","one"))
            queue.offer(customer);queue.offer(community)
            queue.offer(community.copy(dedupeKey="scan-1",payload=org.json.JSONObject()))
            queue.offer(community.copy(dedupeKey="scan-2",payload=org.json.JSONObject()))
            val keys=queue.allPending().map { it.dedupeKey }
            assertTrue(keys.contains(customer.dedupeKey));assertTrue(keys.contains(community.dedupeKey))
            assertFalse(keys.contains("scan-1"));assertTrue(keys.contains("scan-2"))
        } finally { queue.close() }
    }
    @Test fun archivedVerifiedSourceRestoresContextWithoutReactivatingItsShortsQueue() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase("amara_work_queue.db")
        context.deleteDatabase("shorts_queue.db")
        val source = org.json.JSONObject().put("listing_id", "polo").put("shop_scope", "12:34")
            .put("posting_account", "@fixture_shop").put("caption", "Original published caption")
        val receipt = co.sanaa.agent.core.SideEffectTransaction("source-post", co.sanaa.agent.core.CapabilityIds.POST_TIKTOK,
            "@fixture_shop", "hash", null, co.sanaa.agent.core.SideEffectState.VERIFIED, 1000, 2000, "Synthetic proof")
        WorkQueue(context).use { work ->
            co.sanaa.agent.core.shorts.ShortsQueue(context).use { archive ->
                archive.offer(receipt.idempotencyKey, source)
                archive.update(receipt.idempotencyKey, "VERIFIED", "Retained source already processed")
                assertNull(work.boundPayload(receipt.idempotencyKey))
                val restored = co.sanaa.agent.modules.TikTokCommunityContext.publication(receipt, "12:34", "@fixture_shop", sequence {
                    yield(work.boundPayload(receipt.idempotencyKey))
                    yield(archive.sourcePayload(receipt.idempotencyKey))
                })
                assertEquals(source.toString(), restored!!.toString())
                assertNull(archive.next())
            }
        }
    }


    @Test fun priorityYieldPreservesBudgetAndNonrecoverableModelErrorsStopImmediately() {
        var item=TikTokCommunityWork.from("post")!!
        for(event in listOf("BUDGET_DEFERRED","DISCOVERY_STALLED","YIELDED_TO_PRIORITY_WORK","MODEL_DEFERRED"))
            item=TikTokCommunityWork.next(item,event)!!
        assertNull(TikTokCommunityWork.next(item,"BUDGET_DEFERRED"))
        assertEquals(0,TikTokCommunityWork.next(item,"VERIFIED")!!.payload.optInt("community_failures"))
        for(code in listOf("PERMANENT_CLIENT","KEY_NOT_CONFIGURED","POLICY_REJECTED"))
            assertFalse(TikTokCommunityWork.canContinue("MODEL_DEFERRED","",code))
        assertTrue(TikTokCommunityWork.canContinue("MODEL_DEFERRED","","TIMEOUT"))
        assertFalse(TikTokCommunityWork.canContinue("UNCERTAIN",""))
    }
}
