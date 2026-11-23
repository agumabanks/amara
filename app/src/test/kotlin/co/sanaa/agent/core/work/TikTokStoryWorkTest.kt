package co.sanaa.agent.core.work

import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.EXTERNAL_TRIGGER_NEVER_DISPATCHED
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.SideEffectTransaction
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class TikTokStoryWorkTest {
    @Test fun feedAndStoryHaveSeparateStableKeysAndImmutableFacts() {
        val payload=JSONObject().put("caption","Bamboo Clock UGX 100000").put("listing_id","service:24").put("product_fingerprint","exact")
        val story=TikTokStoryWork.from("post-1",payload)!!
        assertEquals("tiktok-story:post-1",story.dedupeKey)
        assertEquals(WorkKind.TIKTOK_STORY_PUBLISH,story.kind)
        assertEquals("exact",story.payload.getString("product_fingerprint"))
        assertFalse(payload.has("source_post_key"))
        val queue=WorkQueue(ApplicationProvider.getApplicationContext())
        try {
            assertEquals(WorkQueue.OfferResult.ACCEPTED,queue.offer(story))
            assertEquals(WorkQueue.OfferResult.DEDUPED,queue.offer(story))
        } finally { queue.close() }
    }
    @Test fun missingCatalogueIdentityCannotBecomeStoryWork() {
        assertNull(TikTokStoryWork.from("post",JSONObject().put("caption","hello")))
    }

    @Test fun dailyCapKeepsPossibleDispatchesAndExcludesProvenNonDispatch() {
        fun receipt(state: SideEffectState, evidence: String = "") =
            SideEffectTransaction(state.name, CapabilityIds.POST_TIKTOK_STORY, "@shop",
                "hash", null, state, 100, 200, evidence)
        val receipts = listOf(
            receipt(SideEffectState.FAILED, EXTERNAL_TRIGGER_NEVER_DISPATCHED),
            receipt(SideEffectState.FAILED, "Legacy outcome where dispatch is unknown"),
            receipt(SideEffectState.UNCERTAIN),
            receipt(SideEffectState.VERIFIED),
            receipt(SideEffectState.CLAIMED),
            receipt(SideEffectState.ACTING),
            receipt(SideEffectState.VERIFICATION_PENDING),
            receipt(SideEffectState.CANCELLED),
            receipt(SideEffectState.EXPIRED),
            receipt(SideEffectState.VERIFIED).copy(createdAt=99),
            receipt(SideEffectState.VERIFIED).copy(capability=CapabilityIds.POST_TIKTOK),
        )
        assertEquals(6, TikTokStoryWork.reservedDispatches(receipts, 100))
    }
}
