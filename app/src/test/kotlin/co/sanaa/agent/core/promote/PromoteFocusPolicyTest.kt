package co.sanaa.agent.core.promote

import org.junit.Assert.*
import org.junit.Test

class PromoteFocusPolicyTest {
    private val start = 2_000_000_000_000L
    private val boost = PromoteCampaign("boost", "Current shop boost", "current-item",
        startsAtMillis = start, durationMillis = 3 * 3_600_000L, targetAdCount = 6,
        targets = listOf(PromoteTarget(PromoteDestination.TIKTOK, "@current_shop", "owner-phone", 19 * 60_000L)),
        status = PromoteStatus.ACTIVE)
    private fun resume(campaigns: List<PromoteCampaign> = listOf(boost),
        device: String = "owner-phone", account: String = "@current_shop",
        owned: Set<String> = setOf("current-item"), now: Long = start,
        existing: Boolean = false) = PromoteFocusPolicy.regularPostingResumesAt(campaigns, device, account, owned, now, existing)

    @Test fun activeScopedBoostPinsOnlyItsAssignedAccount() {
        val campaign = boost.copy(shopScope = "3:4")
        fun pinned(device: String = "owner-phone", account: String = "@current_shop",
            shop: String = "3:4", now: Long = start) =
            PromoteFocusPolicy.pinsTikTokProfile(listOf(campaign), device, account, shop, now)
        assertTrue(pinned())
        assertFalse(pinned(device = "other-phone"))
        assertFalse(pinned(account = "@other_shop"))
        assertFalse(pinned(shop = "3:5"))
        assertFalse(pinned(now = campaign.endsAtMillis))
    }

    @Test fun activeOwnerBoostReservesItsPostingWindow() {
        assertEquals(start + 15 * 60_000L, resume())
        assertEquals(start + 15 * 60_000L, resume(account = "@CURRENT_SHOP"))
    }
    @Test fun anotherDeviceAccountOrShopCannotReserveThisAccount() {
        assertNull(resume(device = "other-phone"))
        assertNull(resume(account = "@other_shop"))
        assertNull(resume(owned = setOf("other-shop-item")))
    }
    @Test fun pausedDraftFinishedOrInvalidBoostsDoNotBlockRoutinePosting() {
        for (status in PromoteStatus.values().filter { it != PromoteStatus.ACTIVE })
            assertNull(resume(listOf(boost.copy(status = status))))
        assertNull(resume(listOf(boost.copy(targetAdCount = 0))))
    }
    @Test fun exactWindowBoundariesDoNotCreateAnIndefiniteHold() {
        assertNull(resume(now = start - 27 * 60_000L - 1))
        assertEquals(start + 15 * 60_000L, resume(now = start - 27 * 60_000L))
        val lastWindowEnd = start + 165 * 60_000L
        assertEquals(lastWindowEnd, resume(now = lastWindowEnd - 1))
        assertNull(resume(now = lastWindowEnd))
        assertNull(resume(now = boost.endsAtMillis))
    }
    @Test fun existingTransactionRecoveryIsNeverDeferredByANewBoost() {
        assertNull(resume(existing = true))
        assertTrue(PromoteFocusPolicy.candidates(listOf(boost), "owner-phone", "@current_shop", start, true).isEmpty())
    }
    @Test fun sparseBoostsLeaveUnrelatedTimesAvailable() {
        val sparse = boost.copy(durationMillis = 6 * 3_600_000L, targetAdCount = 2)
        assertNull(resume(listOf(sparse), now = start + 90 * 60_000L))
        assertEquals(start + 210 * 60_000L, resume(listOf(sparse), now = start + 160 * 60_000L))
    }
    @Test fun overlappingOwnedBoostsReserveUntilTheLastWindowOnly() {
        val later = boost.copy(id = "later", startsAtMillis = start + 60_000L)
        assertEquals(start + 16 * 60_000L, resume(listOf(boost, later), now = start + 60_000L))
        assertNull(resume(listOf(boost, later), now = later.endsAtMillis))
    }
}
