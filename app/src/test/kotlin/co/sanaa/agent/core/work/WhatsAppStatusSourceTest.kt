package co.sanaa.agent.core.work.sources

import co.sanaa.agent.core.work.ThermalState
import co.sanaa.agent.core.work.WorldSnapshot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppStatusSourceTest {
    private val ready = WorldSnapshot(false, true, 80, ThermalState.NORMAL, true, 12, false, 0, 0, 0)

    @Test fun optInIntervalAndUncertainEffectGate() = runBlocking {
        var enabled = false
        var last = 0L
        var uncertain = false
        var at = 20_000_000L
        val source = WhatsAppStatusSource({ enabled }, { 120 }, { last }, { uncertain }, { at })
        assertTrue(source.propose(ready).isEmpty())
        enabled = true
        val first = source.propose(ready).single()
        assertEquals(true, first.payload.optBoolean("status_media"))
        assertEquals(first.dedupeKey, source.propose(ready).single().dedupeKey)
        last = at
        at += 60 * 60_000L
        assertTrue(source.propose(ready).isEmpty())
        at += 60 * 60_000L
        assertEquals(1, source.propose(ready).size)
        uncertain = true
        assertTrue(source.propose(ready).isEmpty())
        uncertain = false
        assertTrue(source.propose(ready.copy(quietHours = true)).isEmpty())
        assertTrue(source.propose(ready.copy(ownerActive = true)).isEmpty())
    }
    @Test fun pendingStatusDoesNotAccumulateMissedBuckets() = runBlocking {
        val source=WhatsAppStatusSource({true},{60},{0L},{false},{20_000_000L},hasPending={true})
        assertTrue(source.propose(ready).isEmpty())
    }
}
