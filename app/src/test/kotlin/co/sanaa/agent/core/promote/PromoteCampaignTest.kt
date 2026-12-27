package co.sanaa.agent.core.promote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PromoteCampaignTest {
    @Test fun sixHourThirtyAdCampaignKeepsTikTokAndGroupSlotsSeparate() {
        val targets = listOf(
            PromoteTarget(PromoteDestination.TIKTOK, "@amara_shop", "tps-device", 10 * 60_000L),
        ) + (1..5).map { index ->
            PromoteTarget(PromoteDestination.WHATSAPP_GROUPS, "group-$index", "tps-device", 60 * 60_000L)
        }
        val campaign = PromoteCampaign(
            id = "phone-boost",
            name = "Phone boost",
            primaryListingId = "phone-1",
            startsAtMillis = 2_000_000_000_000L,
            durationMillis = 6 * 60 * 60_000L,
            targetAdCount = 30,
            targets = targets,
        )

        assertNull(campaign.validationError())
        val slots = PromoteSchedule.slots(campaign)
        assertEquals(30, slots.size)
        assertEquals(5, slots.count { it.target.destination == PromoteDestination.TIKTOK })
        assertEquals(30, slots.map(PromoteSchedule::workKey).distinct().size)
        assertTrue(slots.all { it.primaryListingId == "phone-1" })
    }

    @Test fun scheduleRejectsWhatsAppIntervalsThatCannotFitSixHours() {
        val campaign = PromoteCampaign(
            id = "too-fast",
            name = "Too fast",
            primaryListingId = "phone-1",
            startsAtMillis = 2_000_000_000_000L,
            durationMillis = 6 * 60 * 60_000L,
            targetAdCount = 30,
            targets = listOf(
                PromoteTarget(PromoteDestination.TIKTOK, "@amara_shop", "tps-device", 10 * 60_000L),
                PromoteTarget(PromoteDestination.WHATSAPP_GROUPS, "group-1", "tps-device", 60 * 60_000L),
            ),
        )

        assertNull(campaign.draftValidationError())
        assertNotNull(campaign.validationError())
    }

    @Test fun draftCanBeSavedForOnlyTheCurrentlyReadyDestination() {
        val campaign = PromoteCampaign(
            id = "tiktok-only-draft",
            name = "Phone boost",
            primaryListingId = "phone-1",
            startsAtMillis = 2_000_000_000_000L,
            durationMillis = 6 * 60 * 60_000L,
            targetAdCount = 30,
            targets = listOf(
                PromoteTarget(PromoteDestination.TIKTOK, "@amara_shop", "oppo-device", 19 * 60_000L),
            ),
        )

        assertNull(campaign.draftValidationError())
        assertNotNull(campaign.validationError())
    }

    @Test fun destinationlessDraftCanBeSavedButCannotBeActivated() {
        val campaign = PromoteCampaign(
            id = "waiting-for-destination",
            name = "Phone boost",
            primaryListingId = "phone-1",
            startsAtMillis = 2_000_000_000_000L,
            durationMillis = 6 * 60 * 60_000L,
            targetAdCount = 30,
            targets = emptyList(),
        )

        assertNull(campaign.draftValidationError())
        assertEquals("Choose at least one approved posting destination before activation.", campaign.validationError())
    }

    @Test fun impossibleDiscountPercentageCannotBeActivated() {
        val campaign = PromoteCampaign(
            id = "impossible-discount",
            name = "Weekend offer",
            primaryListingId = "shoe-1",
            startsAtMillis = 2_000_000_000_000L,
            durationMillis = 6 * 60 * 60_000L,
            targetAdCount = 1,
            targets = listOf(PromoteTarget(PromoteDestination.WHATSAPP_GROUPS, "group-1", "tps-device")),
            discount = PromoteDiscount("Weekend offer", "120% off"),
        )

        assertEquals("Discount percentage must be between 0% and 100%.", campaign.validationError())
    }

    @Test fun validPercentageAndNonPercentageOfferRemainAvailableForReview() {
        assertNull(PromoteDiscount("Weekend offer", "25% off").validationError())
        assertNull(PromoteDiscount("Bundle", "UGX 5,000 off").validationError())
    }
}
