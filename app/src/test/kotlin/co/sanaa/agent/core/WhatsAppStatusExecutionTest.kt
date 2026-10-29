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
