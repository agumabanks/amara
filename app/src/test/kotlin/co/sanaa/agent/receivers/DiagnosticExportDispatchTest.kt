package co.sanaa.agent.receivers

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.AgentRuntime
import co.sanaa.agent.workers.DiagnosticExportKind
import co.sanaa.agent.workers.OwnerDiagnosticExportWorker
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DiagnosticExportDispatchTest {
    private lateinit var context: Context
    @Before fun before() {
        AgentRuntime.resetForTest()
        context = ApplicationProvider.getApplicationContext()
    }
    @After fun after() { AgentRuntime.resetForTest() }

    @Test fun coldObservationDispatchReturnsWithoutInitializingRuntime() {
        val calls = mutableListOf<Pair<DiagnosticExportKind, Boolean>>()
        val receiver = ProofOfConceptReceiver { _, kind, surface, _ -> calls += kind to surface }
        receiver.onReceive(context, Intent("co.sanaa.agent.action.EXPORT_OBSERVATION"))
        assertEquals(listOf(DiagnosticExportKind.OBSERVATION to false), calls)
        assertFalse(AgentRuntime.isInitializedForTest())
    }

    @Test fun explicitSurfaceReadIsPassedToTheDeferredWorkerOnly() {
        val calls = mutableListOf<Pair<DiagnosticExportKind, Boolean>>()
        val receiver = ProofOfConceptReceiver { _, kind, surface, _ -> calls += kind to surface }
        receiver.onReceive(context, Intent("co.sanaa.agent.action.EXPORT_OBSERVATION")
            .putExtra("include_surface", true))
        assertEquals(listOf(DiagnosticExportKind.OBSERVATION to true), calls)
        assertFalse(AgentRuntime.isInitializedForTest())
    }

    @Test fun groupExportAlsoDefersRuntimeAndCannotRequestRawSurface() {
        val calls = mutableListOf<Pair<DiagnosticExportKind, Boolean>>()
        val receiver = ProofOfConceptReceiver { _, kind, surface, _ -> calls += kind to surface }
        receiver.onReceive(context, Intent("co.sanaa.agent.action.EXPORT_GROUP_DIAGNOSTICS")
            .putExtra("include_surface", true))
        assertEquals(listOf(DiagnosticExportKind.GROUPS to false), calls)
        assertFalse(AgentRuntime.isInitializedForTest())
    }

    @Test fun deferredRequestBindsWorkerKindAndOnlyAllowsObservationSurface() {
        for (kind in DiagnosticExportKind.entries) {
            val hash="a".repeat(64)
            val request = OwnerDiagnosticExportWorker.request(kind, true,hash)
            assertEquals(OwnerDiagnosticExportWorker::class.java.name, request.workSpec.workerClassName)
            assertEquals(kind.name, request.workSpec.input.getString("kind"))
            assertEquals(kind == DiagnosticExportKind.OBSERVATION,
                request.workSpec.input.getBoolean("include_surface", false))
            assertEquals(hash.takeIf {kind==DiagnosticExportKind.OBSERVATION},request.workSpec.input.getString("reply_contact_hash"))
        }
        assertFalse(AgentRuntime.isInitializedForTest())
    }

    @Test fun schedulerFailureDoesNotCrashReceiverOrExposePrivateError() {
        val receiver = ProofOfConceptReceiver { _, _, _, _ ->
            throw IllegalStateException("private synthetic storage detail")
        }
        receiver.onReceive(context, Intent("co.sanaa.agent.action.EXPORT_OBSERVATION"))
        val log = ShadowLog.getLogsForTag("SanaaAgentPOC").last().msg
        assertTrue(log.contains("IllegalStateException"))
        assertFalse(log.contains("private synthetic"))
        assertFalse(AgentRuntime.isInitializedForTest())
    }

    @Test fun targetedCaseExportPassesOnlyAHashWithoutInitializingRuntime() {
        val hashes=mutableListOf<String?>();val hash="b".repeat(64)
        val receiver=ProofOfConceptReceiver {_,kind,surface,target ->
            assertEquals(DiagnosticExportKind.OBSERVATION,kind);assertFalse(surface);hashes+=target
        }
        receiver.onReceive(context,Intent("co.sanaa.agent.action.EXPORT_OBSERVATION").putExtra("reply_contact_hash",hash))
        assertEquals(listOf(hash),hashes);assertFalse(AgentRuntime.isInitializedForTest())
    }
    @Test fun malformedPrivateContactFilterNeverQueuesAnExport() {
        var calls=0
        val receiver=ProofOfConceptReceiver {_,_,_,_ -> calls++}
        for(value in listOf("Private synthetic name","b".repeat(65),"../private", "")) {
            receiver.onReceive(context,Intent("co.sanaa.agent.action.EXPORT_OBSERVATION").putExtra("reply_contact_hash",value))
        }
        assertEquals(0,calls);assertFalse(AgentRuntime.isInitializedForTest())
        assertThrows(IllegalArgumentException::class.java) {
            OwnerDiagnosticExportWorker.request(DiagnosticExportKind.OBSERVATION,false,"Private synthetic name")
        }
    }
}
