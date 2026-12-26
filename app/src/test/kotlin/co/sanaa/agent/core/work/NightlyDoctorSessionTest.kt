package co.sanaa.agent.core.work

import co.sanaa.agent.core.QuietHoursPolicy
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class NightlyDoctorSessionTest {
    @Test fun explicitOwnerTimezoneWinsAndInvalidValuesCannotCrashMaintenance() {
        assertEquals(ZoneId.of("Africa/Kampala"), NightlyDoctorCleanup.ownerZone("Africa/Kampala", "America/New_York"))
        assertEquals(ZoneId.of("Africa/Kampala"), NightlyDoctorCleanup.ownerZone("invalid-zone", "Africa/Kampala"))
        assertNull(NightlyDoctorCleanup.ownerZone("invalid-zone", ""))
        assertNull(NightlyDoctorCleanup.ownerZone(null, null))
    }
    @Test fun retirementRequiresOnlyOldUnknownGroupEffects() {
        val now = 200_000_000L
        val old = co.sanaa.agent.core.SideEffectTransaction("old", co.sanaa.agent.core.CapabilityIds.BROADCAST_GROUP_WHATSAPP,
            "Group", "hash", null, co.sanaa.agent.core.SideEffectState.UNCERTAIN, now - 86_400_001L, now, "Unknown")
        assertTrue(NightlyDoctorCleanup.canRetireOldEffects(listOf(old), now))
        assertFalse(NightlyDoctorCleanup.canRetireOldEffects(emptyList(), now))
        assertFalse(NightlyDoctorCleanup.canRetireOldEffects(listOf(old.copy(createdAt = now - 86_400_000L)), now))
        assertFalse(NightlyDoctorCleanup.canRetireOldEffects(listOf(old.copy(state = co.sanaa.agent.core.SideEffectState.ACTING)), now))
        assertFalse(NightlyDoctorCleanup.canRetireOldEffects(listOf(old.copy(state = co.sanaa.agent.core.SideEffectState.VERIFICATION_PENDING)), now))
        assertFalse(NightlyDoctorCleanup.canRetireOldEffects(listOf(old.copy(capability = co.sanaa.agent.core.CapabilityIds.REPLY_WHATSAPP)), now))
        assertEquals(co.sanaa.agent.core.SideEffectState.UNCERTAIN, old.state)
    }
    @Test fun previousDayRecoverySelectsOnlySettledUnknownGroupEffectsBeforeLocalMidnight() {
        val cutoff = 200_000_000L
        val old = co.sanaa.agent.core.SideEffectTransaction("old", co.sanaa.agent.core.CapabilityIds.BROADCAST_GROUP_WHATSAPP,
            "Group", "hash", null, co.sanaa.agent.core.SideEffectState.UNCERTAIN, cutoff - 10, cutoff - 1, "Unknown")
        val justUpdated = old.copy(idempotencyKey = "updated", updatedAt = cutoff)
        val today = old.copy(idempotencyKey = "today", createdAt = cutoff)
        val replied = old.copy(idempotencyKey = "reply", capability = co.sanaa.agent.core.CapabilityIds.REPLY_WHATSAPP)
        val active = old.copy(idempotencyKey = "active", state = co.sanaa.agent.core.SideEffectState.ACTING)
        assertEquals(listOf(old), NightlyDoctorCleanup.previousDayUnknownGroupEffects(
            listOf(old, justUpdated, today, replied, active), cutoff))
        assertEquals(co.sanaa.agent.core.SideEffectState.UNCERTAIN, old.state)
    }
    @Test fun midnightDoesNotCreateAnotherMaintenanceSession() {
        val quiet = QuietHoursPolicy.parse("22:00", "06:00")!!
        val zone = ZoneId.of("Africa/Kampala")
        fun day(at: String) = NightlyDoctorCleanup.sessionDay(Instant.parse(at).toEpochMilli(), zone, quiet)
        assertEquals("2026-09-24", day("2026-09-24T20:00:00Z"))
        assertEquals("2026-09-24", day("2026-09-25T02:00:00Z"))
        assertNull(day("2026-09-25T03:00:00Z"))
        assertEquals("2026-09-25", day("2026-09-25T19:00:00Z"))
    }
    @Test fun cleanupDefersActiveWorkWithoutRetiringOrReclassifyingItsEffects() {
        val active=co.sanaa.agent.core.SideEffectTransaction("keep-original",co.sanaa.agent.core.CapabilityIds.REPLY_WHATSAPP,
            "Customer","original-hash",null,co.sanaa.agent.core.SideEffectState.ACTING,100L,200L,"")
        assertEquals("waiting_for_current_work",MaintenanceReadiness.blocker(true,1,emptyList()))
        assertEquals("waiting_for_current_work",MaintenanceReadiness.blocker(true,0,listOf(active)))
        assertEquals(co.sanaa.agent.core.SideEffectState.ACTING,active.state)
        assertEquals("original-hash",active.contentHash)
        assertNull(MaintenanceReadiness.blocker(true,0,listOf(active.copy(state=co.sanaa.agent.core.SideEffectState.UNCERTAIN))))
        assertEquals("owner_off",MaintenanceReadiness.blocker(false,0,emptyList()))
    }
    @Test fun onlyBusyMaintenanceRetriesAndNoSkippedSessionBecomesCompleted() {
        assertTrue(MaintenanceReadiness.shouldRetry(NightlyDoctorResult(false,"waiting_for_current_work")))
        for(reason in listOf("outside_quiet_hours","owner_off","disabled","already_ran_today"))
            assertFalse(MaintenanceReadiness.shouldRetry(NightlyDoctorResult(false,reason)))
        assertFalse(MaintenanceReadiness.shouldRetry(NightlyDoctorResult(true,"completed")))
    }
}
