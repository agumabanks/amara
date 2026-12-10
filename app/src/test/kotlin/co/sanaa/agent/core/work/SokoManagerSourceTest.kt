package co.sanaa.agent.core.work

import co.sanaa.agent.core.work.sources.SokoWorkSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SokoManagerSourceTest {
    private fun snapshot()=WorldSnapshot(false,true,80,ThermalState.NORMAL,true,12,false,0,0,0)
    @Test fun missingManagerDoesNotGenerateAnotherHelpTaskEveryFifteenMinutes()=runBlocking {
        val items=SokoWorkSource(enabled={true},managerAvailable={false}).propose(snapshot())
        assertFalse(items.any { it.payload.optBoolean("manager_orders") })
        assertTrue(items.any { it.kind==WorkKind.SOKO_AUDIT })
    }
    @Test fun configuredManagerCheckAdmitsSessionRecoveryAndDoesNotEnableDisabledModule()=runBlocking {
        val item=SokoWorkSource(enabled={true},managerAvailable={true}).propose(snapshot()).single { it.payload.optBoolean("manager_orders") }
        assertTrue(Capability.SCREEN in item.requires); assertTrue(Capability.NETWORK in item.requires)
        assertTrue(SokoWorkSource(enabled={false},managerAvailable={true}).propose(snapshot()).isEmpty())
    }
}
