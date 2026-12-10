package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RemoteDispatchGuardTest {
    private lateinit var context: Context
    private lateinit var runtime: AgentRuntime

    @Before fun setup() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        AgentRuntime.resetForTest()
        runtime = AgentRuntime.get(context, useEncryptedPrefs = false).awaitReady()
    }
    @After fun cleanup() { AgentRuntime.resetForTest() }

    @Test fun everyExternalCapabilityUsesFreshRemoteControlsAtTheRuntimeBoundary() {
        for (locked in listOf(false, true)) {
            runtime.config.remoteWorkPaused = !locked
            runtime.config.systemLockout = locked
            val expected = runtime.config.remoteWorkBlocker()
            assertNotNull(expected)
            for (spec in CapabilityCatalog.specs.values.filter { it.externalSideEffect })
                assertEquals(spec.id, expected, runtime.sideEffects.businessScopeGuard(spec.id, emptyMap()))
        }
        runtime.config.remoteWorkPaused = false
        runtime.config.systemLockout = false
        assertNull(runtime.config.remoteWorkBlocker())
        // Remote holds must not disable the config-sync owner-power gate.
        assertTrue(runtime.config.ownerAllowsWork())
    }

    @Test fun directOwnerCommandCannotBypassRemoteLockout() = runBlocking {
        runtime.config.systemLockout = true
        val result = AutonomyController(context).execute("send a message", "Customer", "")
        assertFalse(result.success)
        assertEquals("needs_owner", result.status)
        assertEquals(runtime.config.remoteWorkBlocker(), result.message)
    }

    @Test fun remoteHoldArrivingDuringPreflightPreventsDispatch() = runBlocking {
        // Use the production ledger and the same live control function without
        // unrelated device/Terminal gates masking the late-hold transition.
        val runner = SideEffectRunner(SideEffectLedger.from(runtime.memory)).apply {
            businessScopeGuard = { _, _ -> runtime.config.remoteWorkBlocker() }
        }
        for (locked in listOf(false, true)) {
            runtime.config.remoteWorkPaused = false
            runtime.config.systemLockout = false
            val key = "remote-preflight-$locked"
            val result = runner.execute(CapabilityIds.REPLY_WHATSAPP, key, "Customer", "Hello",
                inputs = mapOf("target" to "Customer", "content" to "Hello"),
                preflight = {
                    if (locked) runtime.config.systemLockout = true else runtime.config.remoteWorkPaused = true
                    null
                }, act = { error("Remote hold must prevent dispatch") }, verify = { error("No send") })
            assertTrue(result is SideEffectOutcome.Rejected)
            assertEquals(SideEffectState.CANCELLED, runtime.memory.findSideEffectTransaction(key)?.state)
        }
    }
}
