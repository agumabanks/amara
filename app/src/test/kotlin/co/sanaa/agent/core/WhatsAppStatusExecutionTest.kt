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
@Config(sdk=[35])
class WhatsAppStatusExecutionTest {
    private lateinit var context: Context
    private lateinit var runtime: AgentRuntime
    @Before fun setup() = runBlocking {
        context=ApplicationProvider.getApplicationContext()
        AgentRuntime.resetForTest()
        runtime=AgentRuntime.get(context,useEncryptedPrefs=false).awaitReady()
        OwnerPower(context).setOn(true)
        runtime.config.remoteWorkPaused=false
        runtime.config.systemLockout=false
    }
    @After fun cleanup() {
        AgentRuntime.resetForTest()
        RuntimeStatusBus.clear(AutonomyController.RUNTIME_WORKER_ID)
        OwnerPower(context).setOn(true)
    }
    @Test fun actualControllerAnswersWithoutModelOrExternalTransaction() = runBlocking {
        runtime.config.whatsAppAutomationEnabled=true
        runtime.config.whatsAppInboundEnabled=false
        runtime.config.whatsAppReplyDelaySeconds=30
        val before=runtime.memory.allSideEffectTransactions().size
        val result=AutonomyController(context).execute("Check WhatsApp status. Read only. Do not send or publish anything.","","")
        assertTrue(result.message,result.success)
        assertTrue(result.message.contains("customer replies off"))
        assertTrue(result.message.contains("30 seconds"))
        assertEquals("read_whatsapp_status",result.steps.single()["action"])
        assertEquals(before,runtime.memory.allSideEffectTransactions().size)
    }
    @Test fun chatPauseDoesNotSuppressEnabledStatusOrPermittedGroupCommands() = runBlocking {
        runtime.config.whatsAppAutomationEnabled = false
        runtime.config.whatsAppStatusEnabled = false
        runtime.config.whatsAppGroupsEnabled = false
        val before = runtime.memory.allSideEffectTransactions().size
        val sources = AgentRuntime::class.java.getDeclaredField("workSources").apply { isAccessible = true }
            .get(runtime) as List<*>
        val status = sources.filterIsInstance<co.sanaa.agent.core.work.sources.WhatsAppStatusSource>().single()
        val snapshot = co.sanaa.agent.core.work.WorldSnapshot(false, true, 80,
            co.sanaa.agent.core.work.ThermalState.NORMAL, true, 12, false, 0, 0, 0)
        assertTrue(status.propose(snapshot).isEmpty())
        runtime.config.whatsAppStatusEnabled = true
        assertTrue(status.propose(snapshot).single().payload.optBoolean("status_media"))
        val groups = sources.filterIsInstance<co.sanaa.agent.core.work.sources.WhatsAppGroupSource>().single()
        for (consent in listOf(Permission.ALLOW, Permission.DENY)) {
            runtime.contacts.upsert(DirectoryEntry("group-$consent", "Synthetic market $consent", null, emptySet(),
                true, EntrySource.WHATSAPP, 1L, Ambiguity.UNIQUE, Classification.UNKNOWN,
                CommercialConsent.UNKNOWN, mapOf(Operation.SEND to consent), null, null))
        }
        assertTrue(groups.propose(snapshot).isEmpty())
        val request = requireNotNull(GroupPromotionCommand.parse("Post to all allowed WhatsApp groups"))
        assertTrue(runCatching { OwnerGroupPromotions.queue(runtime, request, "disabled") }.isFailure)
        runtime.config.whatsAppGroupsEnabled = true
        assertEquals("group-ALLOW", groups.propose(snapshot).single().payload.getString("group_id"))
        assertEquals(1, OwnerGroupPromotions.queue(runtime, request, "group-approval").queued)
        assertFalse(runtime.config.whatsAppAutomationEnabled)
        assertEquals(before, runtime.memory.allSideEffectTransactions().size)
    }

    @Test fun remoteHoldBlocksStatusButOwnerStopAllowsOnlyReadOnlyStatus() = runBlocking {
        runtime.config.systemLockout=true
        assertEquals("needs_owner",AutonomyController(context).execute("check status","","").status)
        runtime.config.systemLockout=false
        OwnerPower(context).setOn(false)
        val before=runtime.memory.allSideEffectTransactions().size
        val result=AutonomyController(context).execute("Check WhatsApp status. Read only. Do not send or publish anything.","","")
        assertTrue(result.message,result.success)
        assertEquals("read_whatsapp_status",result.steps.single()["action"])
        assertEquals(before,runtime.memory.allSideEffectTransactions().size)
        assertEquals("needs_owner",AutonomyController(context).execute("send a WhatsApp reply","","").status)
    }
}
