package co.sanaa.agent.modules

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokStandaloneCommunityTest {
    private fun offering(shop: String = "shop-a") = JSONObject()
        .put("shop_scope", shop).put("listing_id", "item-1")
        .put("offering_title", "Business cards").put("offering_summary", "Printed business cards")

    @Test fun standaloneDiscoveryUsesCurrentShopFactsWithoutInventingPublication() {
        val context = TikTokCommunityContext.catalogue("shop-a", "@business", listOf(offering()), 0)!!
        assertTrue(CommunityTopics.scopeMatches(context, "shop-a", "@business"))
        assertEquals("verified_catalogue", context.getString("context_source"))
        assertFalse(context.has("post_ref"))
        assertTrue(CommunityTopics.topics(context).contains("small business branding"))
    }

    @Test fun foreignShopMissingAccountAndIncompleteOfferingsStayUnavailable() {
        assertNull(TikTokCommunityContext.catalogue("shop-b", "@business", listOf(offering()), 0))
        assertNull(TikTokCommunityContext.catalogue("shop-a", "", listOf(offering()), 0))
        assertNull(TikTokCommunityContext.catalogue("shop-a", "@business",
            listOf(offering().put("offering_summary", "")), 0))
        assertNull(TikTokCommunityContext.catalogue("shop-a", "@business", emptyList(), 0))
    }

    @Test fun selectionRotatesWithinEligibleOfferingsAndNeverMutatesCatalogue() {
        val first = offering()
        val second = offering().put("listing_id", "item-2")
        val context = TikTokCommunityContext.catalogue("shop-a", "@business",
            listOf(offering("foreign"), first, second), -1)!!
        assertEquals("item-2", context.getString("listing_id"))
        assertFalse(first.has("posting_account"))
        assertFalse(second.has("caption"))
    }
}
