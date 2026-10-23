package co.sanaa.agent.core.work.sources

import co.sanaa.agent.core.work.ThermalState
import co.sanaa.agent.core.work.WorldSnapshot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppStatusHoldObservationTest {
    private val ready = WorldSnapshot(false, true, 80, ThermalState.NORMAL, true, 12, false, 0, 0, 0)

    @Test fun unresolvedIsReportedDuringOwnerActivityWithoutPublication() = runBlocking {
        val observed = mutableListOf<Boolean>()
        val source = WhatsAppStatusSource({ true }, { 60 }, { 0L }, { true },
            { 20_000_000L }, unresolvedObserved = { observed.add(it) })
        assertTrue(source.propose(ready.copy(ownerActive = true)).isEmpty())
        assertEquals(listOf(true), observed)
    }

    @Test fun unresolvedIsReportedDuringQuietHoursWithoutPublication() = runBlocking {
        val observed = mutableListOf<Boolean>()
        val source = WhatsAppStatusSource({ true }, { 60 }, { 0L }, { true },
            { 20_000_000L }, unresolvedObserved = { observed.add(it) })
        assertTrue(source.propose(ready.copy(quietHours = true)).isEmpty())
        assertEquals(listOf(true), observed)
    }

    @Test fun disabledSourceDoesNotReadOrReportEffects() = runBlocking {
        val source = WhatsAppStatusSource({ false }, { 60 }, { 0L },
            { error("Disabled source read effects") },
            unresolvedObserved = { error("Disabled source reported effects") })
        assertTrue(source.propose(ready).isEmpty())
    }

    @Test fun holdObservationCannotReleaseItAndClearedObservationStillRespectsCadence() = runBlocking {
        var held = true
        val observed = mutableListOf<Boolean>()
        val source = WhatsAppStatusSource({ true }, { 60 }, { 20_000_000L }, { held },
            { 20_000_001L }, unresolvedObserved = { observed.add(it) })
        repeat(2) { assertTrue(source.propose(ready).isEmpty()) }
        held = false
        assertTrue(source.propose(ready).isEmpty())
        assertEquals(listOf(true, false), observed)
    }
}
