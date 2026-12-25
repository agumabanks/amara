package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.TerminalShopIdentity
import co.sanaa.agent.core.promote.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PromoteEventFactsTest {
    @Test fun postingWaitsUseCodedReasonsWithoutExportingProse() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AgentEventOutbox(context).use { outbox ->
            assertEquals("account_interval_wait", outbox.safeReasonCode("Minimum account post interval not reached"))
            assertEquals("account_daily_cap", outbox.safeReasonCode("Daily account ceiling reached"))
            assertEquals("account_hourly_cap", outbox.safeReasonCode("Hourly account cap reached"))
            assertEquals("owner_boost_active", outbox.safeReasonCode("An owner boost is active; regular TikTok ads resume after it ends"))
            assertEquals("service_scan_unconfirmed", outbox.safeReasonCode("The current Terminal service scan returned no verified services."))
            assertEquals("services_manager_unavailable", outbox.safeReasonCode("The Terminal Services manager could not be opened."))
            assertEquals("service_catalogue_unavailable", outbox.safeReasonCode("Terminal unavailable; authenticated service catalogue fallback failed (IOException)."))
            assertEquals("point_of_sale_unavailable", outbox.safeReasonCode("The Soko Point of Sale screen could not be recovered."))
            assertNull(outbox.safeReasonCode("Private contact and message content"))
        }
    }

    @Test fun outcomeCarriesOpaqueCampaignIdentityAndVerifiedProgress() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        context.deleteDatabase("amara_promote.db")
        context.getSharedPreferences("amara_event_binding", 0).edit().clear().commit()
        val shop = TerminalShopIdentity(12, 34, "Private shop", Long.MAX_VALUE, "signed")
        val now = System.currentTimeMillis()
        val campaign = PromoteCampaign("private-campaign", "Private campaign name", "private-product",
            startsAtMillis = now, durationMillis = 3 * 3_600_000L, targetAdCount = 6,
            targets = listOf(PromoteTarget(PromoteDestination.TIKTOK, "@private_account", "private-device", 30 * 60_000L)))
        val slot = PromoteSchedule.slots(campaign).first()
        PromoteCampaignStore(context).use { store ->
            assertTrue(store.save(campaign))
            assertTrue(store.setStatus(campaign.id, PromoteStatus.ACTIVE))
            assertTrue(store.claim(slot))
            assertTrue(store.recordOutcome(campaign.id, 0, SlotOutcome.VERIFIED))
        }
        val item = WorkItem(PromoteSchedule.workKey(slot), Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH,
            payload = JSONObject().put("promote_campaign_id", campaign.id).put("promote_slot_index", 0),
            baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 1)
        AgentEventOutbox(context) { shop }.use { outbox ->
            outbox.bindShop(shop.scope, 1)
            assertTrue(outbox.enqueueOutcome(WorkResult(item, WorkStatus.DONE)))
            val event = outbox.pending().single().second
            val facts = event.getJSONObject("facts")
            UUID.fromString(facts.getString("campaign_id"))
            assertEquals("verified", facts.getString("delivery_outcome"))
            assertEquals(1, facts.getInt("verified_count"))
            assertEquals(5, facts.getInt("pending_count"))
            assertFalse(event.toString().contains("private-"))
            assertFalse(event.toString().contains("Private"))
            outbox.acknowledge(listOf(event.getString("event_id")))
            assertTrue(outbox.enqueueOutcome(WorkResult(item.copy(dedupeKey = "foreign-work"), WorkStatus.DONE)))
            assertFalse(outbox.pending().single().second.getJSONObject("facts").has("campaign_id"))
        }
    }
}
