package co.sanaa.agent.core.growth

import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class GrowthOwnerDispositionTest {
    @Test fun onlyTheOwnersExactPriorDispositionReleasesNewCatalogueSelectionAndOriginalReplayRemainsBlocked() {
        val c=ApplicationProvider.getApplicationContext<android.content.Context>()
        c.deleteDatabase("amara_growth.db");c.deleteDatabase("amara_memory.db")
        c.getSharedPreferences("owner_backlog_archive",0).edit().clear().commit()
        fun listing(id:String)=SokoListing(id,"Office Chair","",1000,"",1,0,0,"https://example.com/$id.jpg",JSONObject().put("slug",id))
        val retired=SideEffectTransaction("old-retired",CapabilityIds.POST_TIKTOK,"tiktok","a".repeat(64),null,SideEffectState.UNCERTAIN,1000,2000,"Original uncertain proof")
        val active=retired.copy(idempotencyKey="still-unresolved",contentHash="b".repeat(64))
        try {
            AmaraMemory(c).use { memory ->
                assertTrue(memory.upsertSideEffectTransaction(retired));assertTrue(memory.upsertSideEffectTransaction(active))
                GrowthStore(c).use { store ->
                    store.bind(retired.idempotencyKey,"tiktok:1:2",listing("released"));store.outcome(retired.idempotencyKey,"UNCERTAIN")
                    store.bind(active.idempotencyKey,"tiktok:1:2",listing("held"));store.outcome(active.idempotencyKey,"UNCERTAIN")
                    store.bind("missing-receipt","tiktok:1:2",listing("missing"));store.outcome("missing-receipt","UNCERTAIN")
                    assertEquals(setOf("released","held","missing"),store.unresolvedListingIds("tiktok:1:2"))
                    assertEquals(1,OwnerBacklogArchive(c).retire(listOf(retired),3000,4000))
                    assertEquals(setOf("held","missing"),store.unresolvedListingIds("tiktok:1:2"))
                    assertEquals(retired,memory.findSideEffectTransaction(retired.idempotencyKey))
                    assertTrue(memory.archivedContentBlocks(CapabilityIds.POST_TIKTOK,"tiktok",retired.contentHash))
                    assertTrue(memory.findSideEffectTransaction(retired.idempotencyKey)!!.state.noAutoRetry)
                    store.bind("another-active","tiktok:1:2",listing("released"));store.outcome("another-active","UNCERTAIN")
                    assertTrue("released" in store.unresolvedListingIds("tiktok:1:2"))
                }
            }
        }finally {
            c.deleteDatabase("amara_growth.db");c.deleteDatabase("amara_memory.db")
            c.getSharedPreferences("owner_backlog_archive",0).edit().clear().commit()
        }
    }
}
