package co.sanaa.agent.core.promote

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PromoteCreativeBuilderTest {
    private val item = SokoListing("7", "Office chair", "Blue fabric.", 120000, "Furniture", 1, 0, 2,
        "https://soko24.co/uploads/chair.jpg", JSONObject().put("slug", "office-chair"))
    private val campaign = PromoteCampaign(
        "campaign", "Weekend", item.id, listOf("8"), 100L, 24 * 3600000L, 4,
        listOf(PromoteTarget(PromoteDestination.WHATSAPP_GROUPS, "group", "device")),
        discount = PromoteDiscount("Weekend", "10% off", 100, 200),
        widgets = listOf(PromoteWidget(PromoteWidget.Type.LOCATION, "Kampala")),
    )
    private val slots = PromoteSchedule.slots(campaign)

    @Test fun multilineGroupCaptionKeepsTheOfferPhotoAndTimeLimitedDiscount() {
        val creative = requireNotNull(PromoteCreativeBuilder.build(campaign, slots.first(), item, nowMillis = 100))
        assertTrue(creative.caption.startsWith("Office chair — UGX 120,000\n"))
        assertTrue(creative.caption.contains("https://soko24.co/product/office-chair\n\nWeekend: 10% off\nKampala"))
        assertEquals(item.imageUrl, creative.imageUrl)
        assertEquals("square", creative.ad.aspect)
        assertEquals("photo", creative.ad.format)
        val later = requireNotNull(PromoteCreativeBuilder.build(campaign, slots[1], item, nowMillis = 200))
        assertFalse(later.caption.contains("10% off"))
        assertNotEquals(creative.ad.template, later.ad.template)
    }

    @Test fun plannedHeadlineIsRetainedWhenLocalFallbackCannotNameTheProduct() {
        val listing = item.copy(title = "Acme Premium Solid Oak Dining Table")
        assertNull(PromoteCreativeBuilder.build(campaign, slots.first(), listing))
        val creative = PromoteCreativeBuilder.build(campaign, slots.first(), listing, headline = "Dining Table")
        assertEquals("Dining Table", creative?.ad?.headline)
    }

    @Test fun supportingOfferCannotReplacePrimaryOrMoveToAnotherSlot() {
        val support = item.copy(id = "8", title = "Office desk", raw = JSONObject().put("slug", "office-desk"))
        assertNull(PromoteCreativeBuilder.build(campaign, slots.last(), item))
        assertNull(PromoteCreativeBuilder.build(campaign, slots.last(), item, support.copy(stock = 0)))
        assertNull(PromoteCreativeBuilder.build(campaign, slots.first().copy(supportingListingId = "8"), item, support))
        val creative = requireNotNull(PromoteCreativeBuilder.build(campaign, slots.last(), item, support))
        assertEquals("7", creative.primaryListingId)
        assertTrue(creative.caption.contains("Also available: Office desk"))
        assertTrue(creative.caption.contains("/product/office-desk"))
    }

    @Test fun invalidStockMediaAndControlCharactersAreStillRejected() {
        val slot = slots.first()
        assertNull(PromoteCreativeBuilder.build(campaign, slot, item.copy(stock = 0)))
        assertNull(PromoteCreativeBuilder.build(campaign, slot, item.copy(imageUrl = null)))
        assertNull(PromoteCreativeBuilder.build(campaign, slot, item.copy(title = "Office chair\u0000")))
        val long = campaign.copy(widgets = List(12) { PromoteWidget(PromoteWidget.Type.FEATURE, "x".repeat(240)) })
        assertNull(PromoteCreativeBuilder.build(long, slot, item))
    }
}
