package co.sanaa.agent.core.promote

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PromoteCreativeBuilderTest {
    private val now = 2_000_000_000_000L
    private val primary = SokoListing("polo", "Staff Polo Shirts", "Cotton staff shirts", 45000L,
        "Clothing", 1, 0, 20, "https://soko24.co/polo.jpg",
        JSONObject().put("slug", "staff-polo").put("shop_scope", "12:34"))

    private fun campaign(destination: PromoteDestination) = PromoteCampaign(
        id = "staff-campaign", name = "Staff clothing", primaryListingId = primary.id,
        startsAtMillis = now, durationMillis = 4 * 3_600_000L, targetAdCount = 4,
        targets = listOf(PromoteTarget(destination, if (destination == PromoteDestination.TIKTOK) "@fixture_shop" else "group-1", "device", 3_600_000L)),
        discount = PromoteDiscount("Launch offer", "UGX 40,000", now, now + 3_600_000L),
        widgets = listOf(PromoteWidget(PromoteWidget.Type.CALL_TO_ACTION, "Ask about sizes")),
    )

    @Test fun tiktokCreativePreservesGeneratedCaptionLineBreaksAndCampaignDetails() {
        val campaign = campaign(PromoteDestination.TIKTOK)
        val creative = PromoteCreativeBuilder.build(campaign, PromoteSchedule.slots(campaign).first(), primary,
            businessName = "Fixture shop", nowMillis = now)
        assertNotNull(creative)
        assertTrue(creative!!.caption.contains('\n'))
        assertTrue(creative.caption.contains("Launch offer: UGX 40,000"))
        assertTrue(creative.caption.contains("Ask about sizes"))
        assertEquals(primary.id, creative.primaryListingId)
        assertTrue(creative.caption.length <= 2200)
        assertFalse(creative.caption.any { it.isISOControl() && it != '\n' })
    }

    @Test fun whatsappGroupCreativeAcceptsNormalMultilineCopy() {
        val campaign = campaign(PromoteDestination.WHATSAPP_GROUPS)
        val creative = PromoteCreativeBuilder.build(campaign, PromoteSchedule.slots(campaign).first(), primary,
            businessName = "Fixture shop", nowMillis = now)
        assertNotNull(creative)
        assertTrue(creative!!.caption.contains('\n'))
        assertTrue(creative.caption.length <= 2000)
    }

    @Test fun expiredDiscountAndWrongListingHaveAccurateOutcomes() {
        val campaign = campaign(PromoteDestination.TIKTOK)
        val slot = PromoteSchedule.slots(campaign).first()
        val creative = PromoteCreativeBuilder.build(campaign, slot, primary, nowMillis = now + 3_600_000L)
        assertNotNull(creative)
        assertFalse(creative!!.caption.contains("Launch offer"))
        assertNull(PromoteCreativeBuilder.build(campaign, slot, primary.copy(id = "other"), nowMillis = now))
    }

    @Test fun supportingListingKeepsThePrimaryAndItsOwnShoppingLink() {
        val supporting = primary.copy(id = "cap", title = "Staff cap", raw = JSONObject().put("slug", "staff-cap"))
        val campaign = campaign(PromoteDestination.TIKTOK).copy(supportingListingIds = listOf(supporting.id))
        val slot = PromoteSchedule.slots(campaign).last()
        val creative = PromoteCreativeBuilder.build(campaign, slot, primary, supporting, nowMillis = now)
        assertNotNull(creative)
        assertEquals(primary.id, creative!!.primaryListingId)
        assertEquals(supporting.id, creative.supportingListingId)
        assertTrue(creative.caption.contains("Staff cap"))
        assertTrue(creative.caption.contains("staff-cap"))
        assertNull(PromoteCreativeBuilder.build(campaign, slot, primary, nowMillis = now))
    }
    @Test fun plannedHeadlineIsUsedForLongCatalogueTitles() {
        val listing = primary.copy(title = "Branded Staff Polo Shirts")
        val campaign = campaign(PromoteDestination.TIKTOK)
        val creative = PromoteCreativeBuilder.build(campaign, PromoteSchedule.slots(campaign).first(), listing,
            nowMillis = now, headline = "Staff Polo Shirts")
        assertNotNull(creative)
        assertEquals("Staff Polo Shirts", creative!!.ad.headline)
    }

    @Test fun nonprintingControlsStillRejectAGroupCaption() {
        val campaign = campaign(PromoteDestination.WHATSAPP_GROUPS)
        assertNull(PromoteCreativeBuilder.build(campaign, PromoteSchedule.slots(campaign).first(),
            primary.copy(title = primary.title + "\u0000"), nowMillis = now))
    }

    @Test fun widgetsCannotExceedTheDestinationCaptionLimit() {
        val campaign = campaign(PromoteDestination.TIKTOK).copy(widgets =
            List(12) { PromoteWidget(PromoteWidget.Type.FEATURE, "x".repeat(240)) })
        assertNull(campaign.validationError())
        assertNull(PromoteCreativeBuilder.build(campaign, PromoteSchedule.slots(campaign).first(), primary, nowMillis = now))
    }


    @Test fun outOfStockOrOtherShopOffersCannotEnterTheCreative() {
        val campaign = campaign(PromoteDestination.WHATSAPP_GROUPS).copy(
            shopScope = "12:34", supportingListingIds = listOf("design"))
        val slot = PromoteSchedule.slots(campaign).last()
        val service = primary.copy(id = "design", title = "Graphic Design", stock = null,
            raw = JSONObject(primary.raw.toString()).put("offering_type", "SERVICE").put("slug", "graphic-design"))
        assertNotNull(PromoteCreativeBuilder.build(campaign, slot, primary, service))
        assertNull(PromoteCreativeBuilder.build(campaign, slot, primary.copy(stock = 0), service))
        assertNull(PromoteCreativeBuilder.build(campaign, slot, primary, service.copy(stock = -1)))
        assertNull(PromoteCreativeBuilder.build(campaign, slot, primary, service.copy(
            raw = JSONObject(service.raw.toString()).put("shop_scope", "12:35"))))
    }
    @Test fun mixedScheduleRotatesBuyerQuestionsPerAudienceAndRetriesKeepTheirCopy() {
        val plan = campaign(PromoteDestination.WHATSAPP_GROUPS).copy(
            targets = campaign(PromoteDestination.WHATSAPP_GROUPS).targets + campaign(PromoteDestination.TIKTOK).targets,
            targetAdCount = 6, discount = null, widgets = emptyList())
        val slots = PromoteSchedule.slots(plan).filter { it.target.destination == PromoteDestination.WHATSAPP_GROUPS }
        assertEquals(listOf(0, 2, 4), slots.map { it.index })
        for ((title, prompt) in listOf("Artemis Sneakers" to "ARTEMIS", "A5 Receipt Books" to "A5",
            "Used Samsung Galaxy" to "battery health")) {
            val listing = primary.copy(title = title, description = "")
            val captions = slots.map { slot ->
                val first = PromoteCreativeBuilder.build(plan, slot, listing, nowMillis = now)!!
                assertEquals(first.caption, PromoteCreativeBuilder.build(plan, slot, listing, nowMillis = now + 1)!!.caption)
                assertEquals(slot.index, first.creativeVariant)
                assertEquals(title, first.ad.catalogueTitle)
                assertTrue(first.caption.contains("$title — 45,000/="))
                assertTrue(first.caption.endsWith("https://soko24.co/product/staff-polo"))
                first.caption.lines()
            }
            assertTrue(captions.first().any { prompt in it })
            assertEquals(3, captions.map { it.first() }.distinct().size)
            assertEquals(3, captions.map { it[it.lastIndex - 1] }.distinct().size)
        }
    }

    @Test fun receiptPitchLeavesOutDisputedCountsAndPreservesTheCatalogueTitle() {
        val title = "Custom A5 Receipt Book (400 Pages 200 top 200 bottom)"
        val listing = primary.copy(title = title, description = "100 pages.",
            raw = JSONObject(primary.raw.toString()).put("offering_type", "SERVICE"))
        val plan = campaign(PromoteDestination.WHATSAPP_GROUPS)
        val creative = PromoteCreativeBuilder.build(plan, PromoteSchedule.slots(plan).first(), listing,
            nowMillis = now, headline = "A5 Receipt Book")!!
        assertEquals(title, creative.ad.catalogueTitle)
        assertFalse("400" in creative.caption || "100 pages" in creative.caption)
        assertTrue("Confirm the page count" in creative.caption)
        assertTrue("From 45,000/=" in creative.caption)
    }

    @Test fun accessoriesAndServicesDoNotInheritBuyerStoriesForPhysicalUnits() {
        val plan = campaign(PromoteDestination.WHATSAPP_GROUPS)
        val slot = PromoteSchedule.slots(plan).first()
        for (title in listOf("Used Phone Cases", "Artemis Shoe Polish", "Digital Receipt Books")) {
            val copy = PromoteCreativeBuilder.build(plan, slot, primary.copy(title = title), nowMillis = now)!!
            assertFalse(copy.caption.contains("Send “ARTEMIS”"))
            if ("Polish" in title) assertFalse(copy.caption.contains("size and colour"))
            assertFalse(copy.caption.contains("battery health"))
            assertFalse(copy.caption.contains("quantity + deadline"))
        }
        val service = primary.copy(title = "Artemis Shoes", raw = JSONObject(primary.raw.toString()).put("offering_type", "SERVICE"))
        assertTrue(PromoteCreativeBuilder.build(plan, slot, service, nowMillis = now)!!.caption.contains("brief and deadline"))
    }
}
