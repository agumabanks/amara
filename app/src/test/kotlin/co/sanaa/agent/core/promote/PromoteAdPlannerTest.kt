package co.sanaa.agent.core.promote

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PromoteAdPlannerTest {
    private val brief = "Canvas shoes. UGX 45,000. Members only. No free delivery."

    @Test fun preserveSellerFactsAndRejectUnqualifiedBadges() {
        val plan = PromoteAdPlanner.fallback(brief, 2, 1)
        val rows = plan.getJSONArray("variants")
        for (index in 0..2) {
            rows.getJSONObject(index).put("headline", "Free delivery")
                .put("sticker", "free delivery").put("highlights", JSONArray(listOf("Members only", "Half price")))
        }
        val accepted = PromoteAdPlanner.validate(brief, 2, plan).getJSONArray("variants")
        for (i in 0..2) {
            val idea = accepted.getJSONObject(i)
            assertEquals("Canvas shoes", idea.getString("headline"))
            assertEquals("", idea.getString("sticker"))
            assertEquals("Members only", idea.getString("visualDescription"))
            assertEquals("UGX 45,000", idea.getString("price"))
        }
        assertEquals("", PromoteAdPlanner.price("UGX 45,000 deposit"))
        assertEquals("", PromoteAdPlanner.price("Was UGX 60,000. Now UGX 45,000."))
        rows.getJSONObject(0).put("order", JSONArray(listOf(0,0)))
        assertThrows(IllegalArgumentException::class.java) { PromoteAdPlanner.validate(brief, 2, plan) }
    }

    @Test fun allStudioTilesFitEveryCanvasAndItsEncoder() {
        for (aspect in listOf("portrait", "feed", "square", "landscape")) {
            for (family in 0..4) {
                val hero = OfferLayout.create(aspect, family).hero
                for (count in 1..5) for (choice in listOf("single", "collage", "pip")) {
                    for (tile in OfferStudioGeometry.boxes(hero, choice, count)) {
                        assertTrue(tile.x >= hero.x && tile.y >= hero.y)
                        assertTrue(tile.x + tile.w <= hero.x + hero.w && tile.y + tile.h <= hero.y + hero.h)
                        assertTrue(tile.w > 0 && tile.h > 0)
                        assertEquals(0, tile.w * 3 / 2 % 2)
                        assertEquals(0, tile.h * 3 / 2 % 2)
                    }
                }
            }
        }
    }
}
