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
        val receiver = ProofOfConceptReceiver { _, kind, surface -> calls += kind to surface }
        receiver.onReceive(context, Intent("co.sanaa.agent.action.EXPORT_OBSERVATION"))
        assertEquals(listOf(DiagnosticExportKind.OBSERVATION to false), calls)
        assertFalse(AgentRuntime.isInitializedForTest())
    }

    @Test fun explicitSurfaceReadIsPassedToTheDeferredWorkerOnly() {
        val calls = mutableListOf<Pair<DiagnosticExportKind, Boolean>>()
        val receiver = ProofOfConceptReceiver { _, kind, surface -> calls += kind to surface }
        receiver.onReceive(context, Intent("co.sanaa.agent.action.EXPORT_OBSERVATION")
            .putExtra("include_surface", true))
        assertEquals(listOf(DiagnosticExportKind.OBSERVATION to true), calls)
        assertFalse(AgentRuntime.isInitializedForTest())
    }

    @Test fun groupExportAlsoDefersRuntimeAndCannotRequestRawSurface() {
        val calls = mutableListOf<Pair<DiagnosticExportKind, Boolean>>()
        val receiver = ProofOfConceptReceiver { _, kind, surface -> calls += kind to surface }
        receiver.onReceive(context, Intent("co.sanaa.agent.action.EXPORT_GROUP_DIAGNOSTICS")
            .putExtra("include_surface", true))
        assertEquals(listOf(DiagnosticExportKind.GROUPS to false), calls)
        assertFalse(AgentRuntime.isInitializedForTest())
    }

    @Test fun deferredRequestBindsWorkerKindAndOnlyAllowsObservationSurface() {
        for (kind in DiagnosticExportKind.entries) {
            val request = OwnerDiagnosticExportWorker.request(kind, true)
            assertEquals(OwnerDiagnosticExportWorker::class.java.name, request.workSpec.workerClassName)
            assertEquals(kind.name, request.workSpec.input.getString("kind"))
            assertEquals(kind == DiagnosticExportKind.OBSERVATION,
                request.workSpec.input.getBoolean("include_surface", false))
        }
        assertFalse(AgentRuntime.isInitializedForTest())
    }

    @Test fun schedulerFailureDoesNotCrashReceiverOrExposePrivateError() {
        val receiver = ProofOfConceptReceiver { _, _, _ ->
            throw IllegalStateException("private synthetic storage detail")
        }
        receiver.onReceive(context, Intent("co.sanaa.agent.action.EXPORT_OBSERVATION"))
        val log = ShadowLog.getLogsForTag("SanaaAgentPOC").last().msg
        assertTrue(log.contains("IllegalStateException"))
        assertFalse(log.contains("private synthetic"))
        assertFalse(AgentRuntime.isInitializedForTest())
    }
}
