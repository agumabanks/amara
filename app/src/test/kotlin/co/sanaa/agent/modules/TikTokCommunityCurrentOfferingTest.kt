package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.SideEffectTransaction
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokCommunityCurrentOfferingTest {
    private val source = JSONObject().put("shop_scope", "12:34").put("posting_account", "@fixture_shop")
        .put("listing_id", "polo").put("caption", "Original published caption")
        .put("offering_title", "Old shirt title").put("offering_summary", "Old price UGX 10,000")
    private val current = SokoListing("polo", "Branded Staff Polo Shirts", "Cotton staff shirts", 45000L,
        "Clothing", 1, 0, 20, "https://soko24.co/polo.jpg", JSONObject().put("shop_scope", "12:34"))

    @Test fun feedResearchAndRepliesUseCurrentTitleAndPriceWithoutChangingPublication() {
        val refreshed = TikTokCommunityContext.currentOffering(source, "12:34", "@fixture_shop", listOf(current))!!
        assertEquals(current.title, refreshed.getString("offering_title"))
        assertEquals(current.summary(), refreshed.getString("offering_summary"))
        assertEquals(source.getString("caption"), refreshed.getString("caption"))
        assertEquals("Old price UGX 10,000", source.getString("offering_summary"))
        assertEquals(current.title, CommunityTopics.topics(refreshed).first())
    }

    @Test fun missingAmbiguousAndDifferentShopOfferingsStayHeld() {
        assertNull(TikTokCommunityContext.currentOffering(source, "12:34", "@fixture_shop", emptyList()))
        assertNull(TikTokCommunityContext.currentOffering(source, "12:34", "@fixture_shop", listOf(current, current)))
        assertNull(TikTokCommunityContext.currentOffering(source, "12:34", "@fixture_shop",
            listOf(current.copy(raw = JSONObject().put("shop_scope", "56:78")))))
        assertNull(TikTokCommunityContext.currentOffering(source, "56:78", "@fixture_shop", listOf(current)))
        assertNull(TikTokCommunityContext.currentOffering(source, "12:34", "@different_account", listOf(current)))
    }

    @Test fun legacyPublicationCanRecoverExactOfferingFacts() {
        val legacy = JSONObject(source.toString()).apply { remove("offering_title"); remove("offering_summary") }
        val refreshed = TikTokCommunityContext.currentOffering(legacy, "12:34", "@FIXTURE_SHOP", listOf(current))!!
        assertEquals(current.summary(), refreshed.getString("offering_summary"))
        assertEquals(source.getString("caption"), refreshed.getString("caption"))
    }
    private val receipt = SideEffectTransaction("source-post", CapabilityIds.POST_TIKTOK,
        "@fixture_shop", "hash", null, SideEffectState.VERIFIED, 1000, 2000, "Synthetic proof")

    @Test fun archivedContextSurvivesQueueCompactionAndRejectsOtherScopes() {
        val foreign = JSONObject(source.toString()).put("shop_scope", "56:78")
        val restored = TikTokCommunityContext.publication(receipt, "12:34", "@fixture_shop",
            sequenceOf(null, foreign, JSONObject(source.toString())))
        assertNotNull(restored)
        assertEquals(source.toString(), restored!!.toString())
        assertNull(TikTokCommunityContext.publication(receipt, "12:34", "@fixture_shop", sequenceOf(foreign)))
    }

    @Test fun presentCheckpointAvoidsArchiveReadAndUnverifiedPublicationCannotStartResearch() {
        var archiveRead = false
        val candidates = sequence {
            yield(source)
            archiveRead = true
            yield(null)
        }
        assertSame(source, TikTokCommunityContext.publication(receipt, "12:34", "@fixture_shop", candidates))
        assertFalse(archiveRead)
        for (invalid in listOf(receipt.copy(state = SideEffectState.UNCERTAIN),
            receipt.copy(target = "@another_account"), receipt.copy(capability = CapabilityIds.POST_TIKTOK_STORY))) {
            assertNull(TikTokCommunityContext.publication(invalid, "12:34", "@fixture_shop", sequenceOf(source)))
        }
    }

}
