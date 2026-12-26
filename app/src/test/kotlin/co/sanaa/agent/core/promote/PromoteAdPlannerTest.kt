package co.sanaa.agent.core.promote

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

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

    @Test fun portraitCollageUsesWideHeroForBothPickerAndEncoder() {
        for (family in listOf(0, 2)) {
            val adjusted = OfferStudioGeometry.frameFamily("portrait", family, "collage", 2)
            val hero = OfferLayout.create("portrait", adjusted).hero
            assertTrue(OfferStudioGeometry.boxes(hero, "collage", 2).all { it.w >= 300 })
            assertEquals(family, OfferStudioGeometry.frameFamily("portrait", family, "single", 2))
            assertEquals(family, OfferStudioGeometry.frameFamily("portrait", family, "collage", 1))
        }
        assertEquals(0, OfferStudioGeometry.frameFamily("square", 0, "collage", 2))
    }

    @Test fun artworkRemovesRepeatedHeadlinesAndKeepsQualifiedOfferDetails() {
        assertEquals("Glitter finish.", PromoteAdPlanner.supportingText(
            "Pink Hummel shoes. Glitter finish.", "Pink Hummel shoes"))
        assertEquals("MEMBERS ONLY.", PromoteAdPlanner.supportingText(
            "Pink shoes! · MEMBERS ONLY. · Members only.", "Pink shoes"))
        assertEquals("UGX 45,000 deposit.", PromoteAdPlanner.supportingText("UGX 45,000 deposit.", "UGX 45,000"))
        assertEquals("", PromoteAdPlanner.supportingText("Pink shoes.", "Pink shoes"))
        assertEquals("Glitter finish.", PromoteAdPlanner.supportingText(
            "Pink shoes. 100,000/=. Glitter finish.", "Pink shoes", "UGX 100000"))
        assertEquals("100,000/= deposit.", PromoteAdPlanner.supportingText(
            "100,000/= deposit.", "UGX 100000"))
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
    @Test fun amountBeforeCurrencyIsRecognisedAsAnExactPriceAndNotAProductHeadline() {
        val brief="School shoes\n100,000/="
        assertEquals("100,000/=",PromoteAdPlanner.price(brief))
        val variant=PromoteAdPlanner.fallback(brief,1,0).getJSONArray("variants").getJSONObject(0)
        assertEquals("School shoes",variant.getString("headline"))
        assertEquals("100,000/=",variant.getString("price"))
        assertEquals("",PromoteAdPlanner.price("100,000/= deposit"))
        assertEquals("",PromoteAdPlanner.price("100,000/= or UGX 150,000"))
    }


    @Test fun productIdentityWinsOverAGenericOpeningWithoutInventingFacts() {
        val brief = "New stock. Pink Hummel shoes. Glitter finish. 100,000/=."
        val fallback = PromoteAdPlanner.fallback(brief, 2, 0)
        val rows = fallback.getJSONArray("variants")
        for (i in 0..2) {
            assertEquals("Pink Hummel shoes", rows.getJSONObject(i).getString("headline"))
            rows.getJSONObject(i).put("headline", "New stock").put("highlights", JSONArray(listOf("Glitter finish")))
        }
        val accepted = PromoteAdPlanner.validate(brief, 2, fallback).getJSONArray("variants")
        for (i in 0..2) {
            assertEquals("Pink Hummel shoes", accepted.getJSONObject(i).getString("headline"))
            assertEquals("100,000/=", accepted.getJSONObject(i).getString("price"))
        }
    }
}
