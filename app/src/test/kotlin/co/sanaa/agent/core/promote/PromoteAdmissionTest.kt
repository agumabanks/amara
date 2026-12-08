package co.sanaa.agent.core.promote

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class PromoteAdmissionTest {
    private val now=Instant.parse("2026-12-07T08:00:00Z").toEpochMilli()
    private val target=PromoteTarget(PromoteDestination.TIKTOK,"@example_shop","device",19*60_000L)
    private fun campaign()=PromoteCampaign("new-boost","Example item","item",startsAtMillis=now-20*60_000L,
        durationMillis=3*3_600_000L,targetAdCount=6,targets=listOf(target),shopScope="1:2",startOnActivation=true)
    @Test fun batteryAdmissionMatchesTheRuntimeHoldAndDoesNotTreatChargingAsReady() {
        for (percent in listOf(0, 8, 15))
            assertNotNull(PromoteAdmission.plan(campaign(),now,emptyMap(),batteryPercent=percent).blocker)
        assertNotNull(PromoteAdmission.plan(campaign(),now,emptyMap(),batteryHeld=true).blocker)
        assertNull(PromoteAdmission.plan(campaign(),now,emptyMap(),batteryPercent=16,batteryHeld=true).blocker)
        assertNull(PromoteAdmission.plan(campaign(),now,emptyMap(),batteryPercent=80).blocker)
    }
    @Test fun delayedDraftStartsWithItsFullWindowAfterAccountCooldown() {
        val eligible=now+19*60_000L
        val plan=PromoteAdmission.plan(campaign(),now,mapOf(PromoteAdmission.key(target) to eligible))
        assertNull(plan.blocker);assertEquals(eligible,plan.startsAt);assertEquals(3*3_600_000L,plan.endsAt-plan.startsAt)
        assertEquals(6,PromoteSchedule.slots(campaign().copy(startsAtMillis=plan.startsAt)).size)
    }
    @Test fun explicitSchedulesAndPausedBoostsDoNotMoveTheirOriginalDates() {
        for(c in listOf(campaign().copy(startOnActivation=false),campaign().copy(status=PromoteStatus.PAUSED))) {
            assertEquals(c.startsAtMillis,PromoteAdmission.plan(c,now,mapOf(PromoteAdmission.key(target) to now+60_000L)).startsAt)
        }
    }
    @Test fun quickBoostWaitsForAnExistingReservationButExplicitConflictIsBlocked() {
        val reserved=PromoteSchedule.slots(campaign().copy(id="other",startsAtMillis=now,status=PromoteStatus.ACTIVE))
        val quick=PromoteAdmission.plan(campaign(),now,emptyMap(),reserved)
        assertNull(quick.blocker);assertTrue(quick.startsAt>=reserved.last().scheduledAtMillis+target.minIntervalMillis)
        assertNotNull(PromoteAdmission.plan(campaign().copy(startsAtMillis=now,startOnActivation=false),now,emptyMap(),reserved).blocker)
    }
    @Test fun dailyCapacityCountsUncertainDispatchesAndDoesNotDoubleCountClaimedSlots() {
        val c=campaign().copy(startsAtMillis=now,status=PromoteStatus.PAUSED)
        val used=List(5) { now-it*60_000L }
        assertNotNull(PromoteAdmission.plan(c,now,emptyMap(),dispatchTimes=used,dailyCap=10).blocker)
        assertNull(PromoteAdmission.plan(c,now,emptyMap(),claimed=setOf(0),dispatchTimes=used,dailyCap=10).blocker)
    }
    @Test fun capacityUsesTheConfiguredCalendarDayAcrossMidnight() {
        val boundary=Instant.parse("2026-12-07T20:30:00Z").toEpochMilli()
        val c=campaign().copy(startsAtMillis=boundary,startOnActivation=false)
        assertNull(PromoteAdmission.plan(c,boundary,emptyMap(),dispatchTimes=List(9) { boundary-60_000L },dailyCap=10).blocker)
    }
    @Test fun deferredRoutineAdsCannotStarveCommentsBetweenOwnerSlots() {
        val active=campaign().copy(startsAtMillis=now,status=PromoteStatus.ACTIVE)
        assertFalse(PromoteFocusPolicy.communityPostImminent(true,listOf(active),"device","@example_shop","1:2",now+16*60_000L) { setOf(0) })
        assertTrue(PromoteFocusPolicy.communityPostImminent(true,listOf(active),"device","@example_shop","1:2",now+24*60_000L) { setOf(0) })
        assertTrue(PromoteFocusPolicy.communityPostImminent(true,listOf(active),"device","@example_shop","other",now+16*60_000L) { setOf(0) })
        assertTrue(PromoteFocusPolicy.communityPostImminent(true,listOf(active.copy(shopScope="")),"device","@example_shop","1:2",now+16*60_000L) { setOf(0) })
    }

    @Test fun groupReservationsBindExactDestinationAndKeepOriginalTransactionsOutsideDeferral() {
        val group=PromoteTarget(PromoteDestination.WHATSAPP_GROUPS,"group-1","device",60*60_000L)
        val active=campaign().copy(targets=listOf(group),targetAdCount=3,startsAtMillis=now,status=PromoteStatus.ACTIVE)
        assertNotNull(PromoteFocusPolicy.groupPostingResumesAt(listOf(active),"device","group-1","1:2",setOf("item"),now))
        assertNull(PromoteFocusPolicy.groupPostingResumesAt(listOf(active),"device","group-2","1:2",setOf("item"),now))
        assertNull(PromoteFocusPolicy.groupPostingResumesAt(listOf(active),"device","group-1","other",setOf("item"),now))
        assertNull(PromoteFocusPolicy.groupPostingResumesAt(listOf(active),"device","group-1","1:2",setOf("item"),now,true))
    }

    @Test fun quickBoostRespectsQuietHoursWithoutLosingItsDuration() {
        val night=Instant.parse("2026-12-07T23:30:00Z").toEpochMilli()
        val c=campaign().copy(startsAtMillis=night)
        val plan=PromoteAdmission.plan(c,night,emptyMap(),quietStart="22:00",quietEnd="06:00",quietTimezone="UTC")
        assertNull(plan.blocker);assertEquals(Instant.parse("2026-12-08T06:00:00Z").toEpochMilli(),plan.startsAt)
        assertEquals(c.durationMillis,plan.endsAt-plan.startsAt)
        val crosses=c.copy(startsAtMillis=Instant.parse("2026-12-07T21:00:00Z").toEpochMilli(),startOnActivation=false)
        assertNotNull(PromoteAdmission.plan(crosses,crosses.startsAtMillis,emptyMap(),quietStart="22:00",quietEnd="06:00",quietTimezone="UTC").blocker)
    }

    @Test fun nominalCadenceMustAlsoLeaveTimeForPreparationAndVerification() {
        val dense=campaign().copy(durationMillis=2*3_600_000L)
        assertNull(dense.validationError())
        assertNotNull(PromoteAdmission.plan(dense,now,emptyMap()).blocker)
        assertNull(PromoteAdmission.plan(campaign(),now,emptyMap()).blocker)
    }

    @Test fun expiredClaimWindowCannotResumeButQueuedWorkMayFinish() {
        val c = campaign().copy(startsAtMillis = now, targetAdCount = 1, durationMillis = 3_600_000L, status = PromoteStatus.PAUSED)
        assertNull(PromoteAdmission.plan(c, now + 1_799_999, emptyMap()).blocker)
        assertTrue(PromoteAdmission.plan(c, now + 1_800_000, emptyMap()).blocker!!.contains("windows have passed"))
        assertNull(PromoteAdmission.plan(c, now + 1_800_000, emptyMap(), claimed = setOf(0)).blocker)
    }

    @Test fun shiftedClaimsRespectQuietHoursAndTheActualCalendarDaysCap() {
        val start = Instant.parse("2026-12-07T23:55:00Z").toEpochMilli()
        val open = start + 10 * 60_000
        val c = campaign().copy(startsAtMillis = start, targetAdCount = 1, status = PromoteStatus.PAUSED)
        val eligible = mapOf(PromoteAdmission.key(target) to open)
        assertTrue(PromoteAdmission.plan(c, start, eligible, quietStart="00:00", quietEnd="06:00", quietTimezone="UTC")
            .blocker!!.contains("quiet hours"))
        assertTrue(PromoteAdmission.plan(c, start, eligible, reserved = listOf(PromoteSchedule.slots(c).single()
            .copy(scheduledAtMillis = open + 23 * 60_000)), dailyCap = 1, timezone = "UTC")
            .blocker!!.contains("daily limit"))
    }

    @Test fun forecastAndDispatchUseTheSameOpenSlotBoundary() {
        val c = campaign().copy(startsAtMillis = now, status = PromoteStatus.ACTIVE)
        val slots = PromoteSchedule.slots(c)
        assertEquals(slots[0], PromoteSchedule.nextOpenOrUpcoming(c, now - 1, emptySet()))
        assertEquals(slots[0], PromoteSchedule.nextOpenOrUpcoming(c, now + 899_999, emptySet()))
        assertEquals(slots[1], PromoteSchedule.nextOpenOrUpcoming(c, now + 900_000, emptySet()))
        assertEquals(slots[1], PromoteSchedule.nextOpenOrUpcoming(c, now, setOf(0)))
        val key = PromoteSchedule.workKey(slots[0])
        assertFalse(PromoteDispatchPolicy.allows(c, key, now - 1))
        assertTrue(PromoteDispatchPolicy.allows(c, key, now))
        assertTrue(PromoteDispatchPolicy.allows(c, key, c.endsAtMillis - 1))
        assertFalse(PromoteDispatchPolicy.allows(c, key, c.endsAtMillis))
        assertNull(PromoteSchedule.nextOpenOrUpcoming(c, c.endsAtMillis, emptySet()))
    }
    @Test fun historyOfAnotherShopCannotFallBackToLegacyEvidence() {
        val c = campaign()
        assertTrue(PromoteScopeProof.belongsTo(c, c.shopScope) { error("Unnecessary lookup") })
        assertFalse(PromoteScopeProof.belongsTo(c, "other") { true })
        assertFalse(PromoteScopeProof.belongsTo(c, "") { true })
        assertFalse(PromoteScopeProof.belongsTo(c.copy(shopScope = ""), "other") { false })
        assertTrue(PromoteScopeProof.belongsTo(c.copy(shopScope = ""), "original") { it.index == 2 })
    }
}
