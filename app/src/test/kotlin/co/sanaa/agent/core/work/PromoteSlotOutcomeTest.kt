package co.sanaa.agent.core.work

import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.SideEffectTransaction
import co.sanaa.agent.core.promote.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PromoteSlotOutcomeTest {
    private val target = PromoteTarget(PromoteDestination.TIKTOK, "@merchant", "device", 60_000L)
    private val slot = PromoteSlot("campaign", 0, 1000, "product", null, target, 0)
    private val key = PromoteSchedule.workKey(slot)
    private val item = WorkItem(key, Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH,
        baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 1)
    private val result = WorkResult(item, WorkStatus.DONE)
    private val verified = SideEffectTransaction(key, CapabilityIds.POST_TIKTOK, "@MERCHANT", "hash", null,
        SideEffectState.VERIFIED, 1000, 2000, "fixture")

    @Test fun uploadedSourcesRetainShopCreativeAndIndependentChannelReceipts() {
        val now = System.currentTimeMillis()
        val offer = UploadedOffer(java.util.UUID.randomUUID().toString(),"1".repeat(64),"2".repeat(64),"image/png","Offer",0,"3".repeat(64))
        val channels = listOf(
            Triple(PromoteDestination.YOUTUBE,WorkKind.YOUTUBE_SHORT_PUBLISH,CapabilityIds.POST_YOUTUBE_SHORT),
            Triple(PromoteDestination.INSTAGRAM,WorkKind.INSTAGRAM_PUBLISH,CapabilityIds.POST_INSTAGRAM),
            Triple(PromoteDestination.WHATSAPP_STATUS,WorkKind.WA_BROADCAST,CapabilityIds.POST_WHATSAPP_MEDIA_STATUS))
        val campaign = PromoteCampaign(id=offer.id,name="Offer",primaryListingId="",uploadedOffer=offer,
            startsAtMillis=now,durationMillis=3_600_000L,targetAdCount=channels.size,shopScope="1:2",
            targets=channels.map { target.copy(destination=it.first,targetId=if(it.first==PromoteDestination.WHATSAPP_STATUS) "status" else "@store") })
        PromoteCampaignStore(RuntimeEnvironment.getApplication()).use { store ->
            assertTrue(store.save(campaign))
            assertEquals(campaign,store.campaign(campaign.id))
        }
        for ((i,slot) in PromoteSchedule.slots(campaign).withIndex()) {
            val channel = channels[i]
            val payload = JSONObject().put("instagram_account","@store").put("youtube_channel","@store").put("status_media",true)
            val work = item.copy(kind=channel.second,dedupeKey=PromoteSchedule.workKey(slot),payload=payload)
            val receipt = verified.copy(capability=channel.third,idempotencyKey=work.dedupeKey,target=slot.target.targetId)
            assertEquals(SlotOutcome.VERIFIED,promoteSlotOutcome(slot,result.copy(item=work),receipt))
            assertEquals(SlotOutcome.UNCERTAIN,promoteSlotOutcome(slot,result.copy(item=work),receipt.copy(target="other")))
        }
    }

    @Test fun uploadedChannelQueuesRespectDeviceShopWindowAndClaim() {
        val ctx = RuntimeEnvironment.getApplication()
        val snapshot = WorldSnapshot(false,true,90,ThermalState.NORMAL,true,13,false,0,0,0)
        val channels = listOf(
            Triple(PromoteDestination.YOUTUBE,Domain.YOUTUBE,WorkKind.YOUTUBE_SHORT_PUBLISH),
            Triple(PromoteDestination.INSTAGRAM,Domain.INSTAGRAM,WorkKind.INSTAGRAM_PUBLISH),
            Triple(PromoteDestination.WHATSAPP_STATUS,Domain.WHATSAPP,WorkKind.WA_BROADCAST))
        PromoteCampaignStore(ctx).use { store ->
            for ((destination, domain, kind) in channels) {
                val id = java.util.UUID.randomUUID().toString()
                val offer = UploadedOffer(id,"a".repeat(64),"b".repeat(64),"video/mp4","Service",0,"c".repeat(64))
                val campaign = PromoteCampaign(id=id,name="Service",primaryListingId="",uploadedOffer=offer,
                    startsAtMillis=System.currentTimeMillis()-1000,durationMillis=3_600_000L,targetAdCount=1,shopScope="1:2",
                    targets=listOf(PromoteTarget(destination,if (domain==Domain.WHATSAPP) "status" else "@merchant","phone")))
                assertTrue(store.save(campaign))
                assertTrue(store.setStatus(id,PromoteStatus.ACTIVE))
                var shop = "9:9"
                var device = "other"
                val queue = co.sanaa.agent.core.work.sources.UploadedChannelSource(domain,destination,kind,store,{shop},{device})
                kotlinx.coroutines.runBlocking {
                    assertTrue(queue.propose(snapshot).isEmpty())
                    shop = "1:2"
                    assertTrue(queue.propose(snapshot).isEmpty())
                    device = "phone"
                    assertTrue(queue.propose(snapshot.copy(ownerActive=true)).isEmpty())
                    val item = queue.propose(snapshot).single()
                    val slot = PromoteSchedule.slots(campaign).single()
                    assertEquals(kind,item.kind)
                    assertEquals(PromoteSchedule.workKey(slot),item.dedupeKey)
                    assertEquals(id,item.payload.getString("promote_campaign_id"))
                    assertTrue(store.claim(slot))
                    assertTrue(queue.propose(snapshot).isEmpty())
                }
            }
        }
    }

    @Test fun expiredRetryRecordsPreparationFailureAndPreservesOriginalDispatchEvidence() {
        val tracked = item.copy(deadline = 1000L, payload = JSONObject().put("promote_campaign_id", "campaign"))
        val failed = WorkResult(tracked, WorkStatus.FAILED, failure = FailureInfo(FailureClass.APP_STATE, "Profile unavailable", true))
        assertSame(failed, finishExpiredPromoteRetry(failed, 900L) { RecoveryDecision.Requeue(99) })
        val terminal = finishExpiredPromoteRetry(failed, 900L) { RecoveryDecision.Requeue(100) }
        assertFalse(terminal.failure!!.recoverable)
        assertEquals(SlotOutcome.FAILED, promoteSlotOutcome(slot, terminal, null))
        assertEquals(SlotOutcome.UNCERTAIN, promoteSlotOutcome(slot, terminal, verified.copy(state = SideEffectState.ACTING)))
        assertEquals(SlotOutcome.VERIFIED, promoteSlotOutcome(slot, terminal, verified))
        val ordinary = failed.copy(item = item.copy(deadline = 1000L))
        assertSame(ordinary, finishExpiredPromoteRetry(ordinary, 1000L) { error("Ordinary work") })
    }

    @Test fun genericCompletionCannotProvePublication() {
        assertEquals(SlotOutcome.UNCERTAIN, promoteSlotOutcome(slot, result, null))
        assertEquals(SlotOutcome.HELD, promoteSlotOutcome(slot, result.copy(noExternalAction = true), null))
        assertEquals(SlotOutcome.HELD, promoteSlotOutcome(slot, result.copy(status = WorkStatus.ESCALATED), null))
    }

    @Test fun verifiedReceiptRequiresSameSlotAccountAndCapability() {
        assertEquals(SlotOutcome.VERIFIED, promoteSlotOutcome(slot, result, verified))
        for (other in listOf(verified.copy(target = "@another"), verified.copy(idempotencyKey = "other"),
            verified.copy(capability = CapabilityIds.POST_TIKTOK_STORY))) {
            assertEquals(SlotOutcome.UNCERTAIN, promoteSlotOutcome(slot, result, other))
        }
        assertNull(promoteSlotOutcome(slot.copy(index = 1), result, verified))
        assertNull(promoteSlotOutcome(slot, result.copy(item = item.copy(kind = WorkKind.TIKTOK_COMMENT_REPLY)), verified))
    }

    @Test fun groupVerificationRequiresApprovedGroupIdAndExactReceiptTarget() {
        val group = slot.copy(target = PromoteTarget(PromoteDestination.WHATSAPP_GROUPS, "group-1", "device", 60_000L))
        val groupItem = item.copy(dedupeKey = PromoteSchedule.workKey(group), kind = WorkKind.WA_BROADCAST,
            domain = Domain.WHATSAPP, payload = JSONObject().put("group_id", "group-1").put("group_target", "Test group"))
        val work = result.copy(item = groupItem)
        val receipt = verified.copy(capability = CapabilityIds.BROADCAST_GROUP_WHATSAPP,
            idempotencyKey = groupItem.dedupeKey, target = "Test group")
        assertEquals(SlotOutcome.VERIFIED, promoteSlotOutcome(group, work, receipt))
        assertEquals(SlotOutcome.UNCERTAIN, promoteSlotOutcome(group, work, receipt.copy(target = "Other group")))
        groupItem.payload.put("group_id", "different-group")
        assertEquals(SlotOutcome.UNCERTAIN, promoteSlotOutcome(group, work, receipt))
    }

    @Test fun interruptedDispatchKeepsUncertaintyAndPreparationRemainsRetryable() {
        for (state in listOf(SideEffectState.ACTING, SideEffectState.VERIFICATION_PENDING, SideEffectState.UNCERTAIN)) {
            assertEquals(SlotOutcome.UNCERTAIN, promoteSlotOutcome(slot, result.copy(status = WorkStatus.SKIPPED), verified.copy(state = state)))
        }
        val retry = result.copy(status = WorkStatus.FAILED, failure = FailureInfo(FailureClass.APP_STATE, "Transient", true))
        assertNull(promoteSlotOutcome(slot, retry, null))
        assertNull(promoteSlotOutcome(slot, retry, verified.copy(state = SideEffectState.FAILED)))
        assertNull(promoteSlotOutcome(slot, result.copy(yieldedBeforeDispatch = true), null))
        assertEquals(SlotOutcome.FAILED, promoteSlotOutcome(slot, retry.copy(failure = retry.failure!!.copy(recoverable = false)), null))
    }

    @Test fun laterWritersCannotDowngradeVerifiedOrDiscardUnresolvedReceipts() {
        val context = RuntimeEnvironment.getApplication()
        val now = System.currentTimeMillis()
        val campaign = PromoteCampaign(id = "receipt-regression", name = "Fixture", primaryListingId = "product",
            startsAtMillis = now, durationMillis = 3_600_000L, targetAdCount = 1, targets = listOf(target))
        PromoteCampaignStore(context).use { first ->
            assertTrue(first.save(campaign))
            assertTrue(first.setStatus(campaign.id, PromoteStatus.ACTIVE))
            assertTrue(first.claim(PromoteSchedule.slots(campaign).single(), now))
            assertTrue(first.recordOutcome(campaign.id, 0, SlotOutcome.UNCERTAIN, "Awaiting independent evidence"))
        }
        PromoteCampaignStore(context).use { later ->
            assertFalse(later.recordOutcome(campaign.id, 0, SlotOutcome.HELD))
            assertTrue(later.recordOutcome(campaign.id, 0, SlotOutcome.VERIFIED, "Verified receipt"))
            assertFalse(later.recordOutcome(campaign.id, 0, SlotOutcome.UNCERTAIN))
            assertFalse(later.recordOutcome(campaign.id, 0, SlotOutcome.FAILED))
            assertEquals(SlotOutcome.VERIFIED, later.slots(campaign.id).single().outcome)
        }
    }

    @Test fun preparationClaimSurvivesRestartAndAcceptsLateOriginalVerification() {
        val context = RuntimeEnvironment.getApplication()
        val now = System.currentTimeMillis()
        val campaign = PromoteCampaign(id = "slow-verification", name = "Fixture", primaryListingId = "product",
            startsAtMillis = now, durationMillis = 3 * 3_600_000L, targetAdCount = 6, targets = listOf(target))
        val firstSlot = PromoteSchedule.slots(campaign).first()
        PromoteCampaignStore(context).use { store ->
            assertTrue(store.save(campaign))
            assertTrue(store.setStatus(campaign.id, PromoteStatus.ACTIVE))
            assertTrue(store.claim(firstSlot, now + 1))
        }
        PromoteCampaignStore(context).use { reopened ->
            assertFalse(reopened.claim(firstSlot, now + 20 * 60_000L))
            assertEquals(SlotOutcome.CLAIMED, reopened.slots(campaign.id).single().outcome)
            assertTrue(reopened.recordOutcome(campaign.id, 0, SlotOutcome.VERIFIED, "Original transaction verified"))
            val progress = PromoteProgress.from(campaign.copy(status = PromoteStatus.ACTIVE),
                reopened.slots(campaign.id), now + 20 * 60_000L)
            assertEquals(1, progress.verified)
            assertEquals(0, progress.missed)
            assertEquals(5, progress.pending)
        }
    }
}
