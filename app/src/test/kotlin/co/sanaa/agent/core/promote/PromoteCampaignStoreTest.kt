package co.sanaa.agent.core.promote

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.work.WorkQueue
import co.sanaa.agent.core.work.WorkResult
import co.sanaa.agent.core.work.WorkStatus
import co.sanaa.agent.core.work.ThermalState
import co.sanaa.agent.core.work.WorldSnapshot
import co.sanaa.agent.core.work.sources.GroupDestination
import co.sanaa.agent.core.work.sources.PromoteCampaignSource
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PromoteCampaignStoreTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val store by lazy { PromoteCampaignStore(context) }
    private val now = System.currentTimeMillis()
    private val hour = 3600000L
    private val group = PromoteTarget(PromoteDestination.WHATSAPP_GROUPS, "group", "device")
    private val draft = PromoteCampaign("weekend", "Weekend", "7", startsAtMillis = now - hour * 3,
        durationMillis = hour * 2, targetAdCount = 2, targets = listOf(group))
    private fun activate(campaign: PromoteCampaign = draft): PromoteCampaign {
        assertTrue(store.save(campaign))
        assertTrue(store.setStatus(campaign.id, PromoteStatus.ACTIVE))
        return requireNotNull(store.campaign(campaign.id))
    }
    @After fun close() = store.close()

    @Test fun oldDraftGetsFullWindowOnFirstActivationOnly() {
        val active = activate()
        assertTrue(active.startsAtMillis >= now)
        assertEquals(2 * hour, active.endsAtMillis - active.startsAtMillis)
        assertTrue(store.setStatus(active.id, PromoteStatus.PAUSED))
        assertTrue(store.setStatus(active.id, PromoteStatus.ACTIVE))
        assertEquals(active, store.campaign(active.id))
    }

    @Test fun futureStartIsRespectedAndNoBacklogIsReleased() {
        val active = activate(draft.copy(startsAtMillis = now + hour))
        assertEquals(now + hour, active.startsAtMillis)
        assertTrue(PromoteSchedule.dueSlots(active, now).isEmpty())
        assertTrue(PromoteSchedule.dueSlots(active, now + hour + hour / 2).isEmpty())
        assertEquals(1, PromoteSchedule.dueSlots(active, now + 2 * hour).single().index)
        assertTrue(PromoteSchedule.dueSlots(active, active.endsAtMillis).isEmpty())
    }

    @Test fun repeatExecutionCannotDowngradeVerifiedReceipt() {
        val active = activate(draft.copy(startsAtMillis = now))
        val slot = PromoteSchedule.slots(active).first()
        assertTrue(store.claim(slot, active.startsAtMillis))
        assertFalse(store.claim(slot, active.startsAtMillis))
        assertTrue(store.recordOutcome(active.id, 0, SlotOutcome.VERIFIED))
        assertFalse(store.recordOutcome(active.id, 0, SlotOutcome.UNCERTAIN))
        assertEquals(1, store.settleExpired(active.endsAtMillis))
        assertEquals(0, store.settleExpired(active.endsAtMillis))
        assertEquals(listOf(SlotOutcome.VERIFIED, SlotOutcome.MISSED), store.slots(active.id).map { it.outcome })
    }

    @Test fun pausedCampaignExpiresEvenWhenDeviceCannotPost() = runBlocking {
        val active = activate(draft.copy(startsAtMillis = now))
        assertTrue(store.setStatus(active.id, PromoteStatus.PAUSED))
        val source = PromoteCampaignSource(store, { "device" }, { false }, { emptyList() }, now = { active.endsAtMillis })
        assertTrue(source.propose(world.copy(quietHours = true)).isEmpty())
        assertEquals(PromoteStatus.COMPLETED, store.campaign(active.id)?.status)
        assertEquals(2, store.slots(active.id).count { it.outcome == SlotOutcome.MISSED })
    }

    private val world = WorldSnapshot(false, true, 80, ThermalState.NORMAL, true, 12, false, 0, 0, 0)
    @Test fun sourceOnlyReleasesDueWorkOnTheApprovedDeviceAndGroup() = runBlocking {
        val active = activate(draft.copy(startsAtMillis = now))
        fun source(device: String, allowed: Boolean) = PromoteCampaignSource(store, { device }, { true },
            { listOf(GroupDestination("group", "Market")) }, { allowed }, { active.startsAtMillis })
        assertTrue(source("other", true).propose(world).isEmpty())
        assertTrue(source("device", false).propose(world).isEmpty())
        val source = source("device", true)
        assertTrue(source.propose(world.copy(quietHours = true)).isEmpty())
        val item = source.propose(world).single()
        val slot = PromoteSchedule.slots(active).first()
        assertEquals(PromoteSchedule.workKey(slot), item.dedupeKey)
        assertEquals("7", item.payload.getString("promote_primary_listing_id"))
        assertTrue(store.claim(slot, active.startsAtMillis))
        assertTrue(source.propose(world).isEmpty())
    }

    @Test fun queuedOccurrenceDoesNotStarveAnotherDueCampaign() = runBlocking {
        val anotherGroup = group.copy(targetId = "group2")
        val first = activate()
        val second = activate(draft.copy(id = "sale", targets = listOf(anotherGroup)))
        WorkQueue(context).use { queue ->
            val source = PromoteCampaignSource(store, { "device" }, { true },
                { listOf(GroupDestination("group", "Market"), GroupDestination("group2", "Offers")) },
                alreadyQueued = { queue.boundPayload(it) != null })
            repeat(2) {
                val work = source.propose(world).single()
                assertEquals(WorkQueue.OfferResult.ACCEPTED, queue.offer(work))
            }
            assertTrue(source.propose(world).isEmpty())
            assertEquals(setOf(first.id, second.id), queue.allPending().map { it.payload.getString("promote_campaign_id") }.toSet())
        }
    }

    @Test fun pauseCancellationAndDeadlineStopAnAlreadyClaimedSend() {
        val active = activate()
        val slot = PromoteSchedule.slots(active).first()
        assertFalse(store.canDispatch(slot))
        assertTrue(store.claim(slot))
        assertTrue(store.canDispatch(slot))
        assertFalse(store.canDispatch(slot.copy(creativeVariant = 44)))
        assertFalse(store.canDispatch(slot, PromoteSchedule.deadline(active, slot)))
        assertEquals(setOf("group"), store.reservedGroups("device"))
        assertTrue(store.reservedGroups("device", active.startsAtMillis - 1).isEmpty())
        assertTrue(store.reservedGroups("other").isEmpty())
        assertTrue(store.setStatus(active.id, PromoteStatus.PAUSED))
        assertFalse(store.canDispatch(slot))
        assertTrue(store.reservedGroups("device").isEmpty())
        assertTrue(store.setStatus(active.id, PromoteStatus.CANCELLED))
        assertFalse(store.canDispatch(slot))
        assertFalse(store.setStatus(active.id, PromoteStatus.ACTIVE))
        val cancelled = requireNotNull(store.campaign(active.id))
        val progress = PromoteDelivery.progress(cancelled, store.slots(active.id), now)
        assertEquals(0, progress["pending"])
        assertEquals(1, progress["uncertain"])
    }

    @Test fun missingReceiptIsNeverProofAndMismatchedQueueKeyCannotClaim() = runBlocking {
        val active = activate()
        val source = PromoteCampaignSource(store, { "device" }, { true }, { listOf(GroupDestination("group", "Market")) })
        val work = source.propose(world).single()
        val invalid = WorkResult(work.copy(dedupeKey = "other"), WorkStatus.DONE)
        PromoteDelivery.settle(store, invalid, SideEffectState.VERIFIED)
        assertTrue(store.slots(active.id).isEmpty())
        val result = WorkResult(work, WorkStatus.DONE)
        PromoteDelivery.settle(store, result, null)
        assertEquals(SlotOutcome.UNCERTAIN, store.slots(active.id).single().outcome)
        PromoteDelivery.settle(store, result, SideEffectState.VERIFIED)
        assertEquals(SlotOutcome.VERIFIED, store.slots(active.id).single().outcome)
        assertFalse(store.canDispatch(PromoteSchedule.slots(active).first()))
    }

    @Test fun expiredClaimIsUncertainAndMissedSlotsAreVisibleBeforeCampaignEnd() {
        val active = activate()
        val halfway = active.startsAtMillis + hour
        val progress = PromoteDelivery.progress(active, emptyList(), halfway)
        assertEquals(1, progress["missed"])
        assertEquals(1, progress["pending"])
        assertTrue(store.claim(PromoteSchedule.slots(active).last(), halfway))
        assertEquals(1, PromoteDelivery.progress(active, store.slots(active.id), halfway)["pending"])
        val overdue = PromoteDelivery.progress(active, store.slots(active.id), active.endsAtMillis - 1)
        assertEquals(1, overdue["uncertain"])
        assertEquals(0, overdue["pending"])
        assertEquals(SlotOutcome.CLAIMED, store.slots(active.id).single().outcome)
        store.settleExpired(active.endsAtMillis)
        assertEquals(listOf(SlotOutcome.MISSED, SlotOutcome.UNCERTAIN), store.slots(active.id).map { it.outcome })
    }

    @Test fun targetCadenceCannotBeBypassedAndEverySelectionMustFit() {
        assertNotNull(draft.copy(targets = listOf(group, group.copy(minIntervalMillis = 60000L))).validationError())
        assertNotNull(draft.copy(targetAdCount = 3).validationError())
        assertNotNull(draft.copy(targets = listOf(group, group.copy(targetId = "b")), targetAdCount = 1).selectionError())
        assertNotNull(draft.copy(supportingListingIds = listOf("8")).selectionError())
    }

    @Test fun deliveryReportUsesSlotTargetsAndDoesNotExposeDispatchDetails() {
        val active = activate(draft.copy(targets = listOf(group, group.copy(targetId = "second"))))
        val slot = PromoteSchedule.slots(active).first()
        assertTrue(store.claim(slot))
        assertTrue(store.recordOutcome(active.id, 0, SlotOutcome.HELD, "private diagnostic"))
        val report = PromoteDelivery.progress(active, store.slots(active.id), active.endsAtMillis)
        val rows = report["deliveries"] as List<*>
        assertEquals(1, report["held"])
        assertEquals(1, report["missed"])
        assertEquals("group", (rows.first() as Map<*, *>)["targetId"])
        assertEquals("HELD", (rows.first() as Map<*, *>)["outcome"])
        assertEquals("second", (rows.last() as Map<*, *>)["targetId"])
        assertEquals("MISSED", (rows.last() as Map<*, *>)["outcome"])
        assertFalse(report.toString().contains("private diagnostic"))
        assertFalse(report.toString().contains("device"))
    }
}
