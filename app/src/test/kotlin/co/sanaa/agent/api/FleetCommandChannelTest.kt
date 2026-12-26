package co.sanaa.agent.api

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.core.AmaraMemory
import co.sanaa.agent.core.OwnerPower
import co.sanaa.agent.core.SecureConfig
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Proves the missing device half of the fleet channel: the device polls the
 * typed queue, acknowledges receipt and reports a terminal outcome, and never
 * executes an unknown command from the wire.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FleetCommandChannelTest {
    private lateinit var context: Context
    private lateinit var config: SecureConfig
    private lateinit var backend: BackendSync
    private lateinit var server: MockWebServer
    private lateinit var executor: FleetCommandExecutor

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(AmaraMemory.DATABASE_NAME)
        config = SecureConfig(context, useEncryptedPrefs = false)
        OwnerPower(context).setOn(true)
        config.configSyncEnabled = true
        config.agentToken = "fleet-test-token"
        config.deviceId = "fleet-test-device"
        config.backendUrl = "http://127.0.0.1:1/api/agent"
        server = MockWebServer()
        server.start()
        config.backendUrl = server.url("/api/agent").toString().trimEnd('/')
        backend = BackendSync(context, config, null)
        executor = FleetCommandExecutor(context, config, AccessibilityActions(context, null))
    }

    @After
    fun tearDown() {
        backend.eventOutbox.close()
        backend.healthOutbox.close()
        server.shutdown()
    }

    @Test
    fun pollsQueueAndAcknowledgesTypedCommand() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(
            """{"commands":[{"id":"cmd-1","command":"ask_status","payload":{},"issued_at":"2026-01-01T00:00:00Z"}]}"""
        ))
        val pending = backend.pendingFleetCommands()
        assertEquals(1, pending.size)
        assertEquals("ask_status", pending.first().optString("command"))
        assertEquals("/api/agent/fleet-commands/fleet-test-device", server.takeRequest().path)

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"received":true}"""))
        assertTrue(backend.acknowledgeFleetCommand("cmd-1", "acked"))
        val ack = server.takeRequest()
        assertEquals("/api/agent/fleet-commands/fleet-test-device/cmd-1/acknowledge", ack.path)
        assertEquals("acked", JSONObject(ack.body.readUtf8()).optString("state"))

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"received":true}"""))
        assertTrue(backend.reportFleetCommand("cmd-1", "done"))
        val report = server.takeRequest()
        assertEquals("/api/agent/fleet-commands/fleet-test-device/cmd-1/report", report.path)
        assertEquals("done", JSONObject(report.body.readUtf8()).optString("state"))
    }

    @Test
    fun onlyExplicitMatchingClaimCanStartWork() = runBlocking {
        val id = "550e8400-e29b-41d4-a716-446655440000"
        server.enqueue(MockResponse().setBody("""{"command_id":"$id","claimed":true}"""))
        assertTrue(backend.claimFleetCommand(id))
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/agent/fleet-commands/fleet-test-device/$id/claim", request.path)
        for (body in listOf("""{"command_id":"$id","claimed":false}""",
            """{"claimed":true,"command_id":"another"}""", """{"received":true}""")) {
            server.enqueue(MockResponse().setBody(body))
            assertFalse(backend.claimFleetCommand(id))
        }
        server.enqueue(MockResponse().setResponseCode(409))
        assertFalse(backend.claimFleetCommand(id))
        assertFalse(backend.claimFleetCommand("invalid"))
        config.configSyncEnabled = false
        assertFalse(backend.claimFleetCommand(id))
        assertEquals(5, server.requestCount)
    }

    @Test
    fun resumeNeverClearsAnIndependentSystemLock() {
        config.systemLockout = true
        config.systemLockoutReason = "owner lock"
        executor.execute("resume_work", JSONObject())
        assertTrue(config.systemLockout)
        assertEquals("owner lock", config.systemLockoutReason)
    }

    @Test
    fun lostReportAndRepeatedPollNeverExecuteTheActionAgain() = runBlocking {
        val id = "550e8400-e29b-41d4-a716-446655440000"
        val poll = """{"commands":[{"id":"$id","command":"clear_work_queue","target_state":"pending"}]}"""
        var executions = 0
        val commands = FleetCommandExecutor(context, config, AccessibilityActions(context),
            object : FleetCommandExecutor.QueueActions {
                override fun cancelRoutine(): Int { executions++; return 2 }
            })
        server.enqueue(MockResponse().setBody(poll))
        server.enqueue(MockResponse().setBody("""{"command_id":"$id","claimed":true}"""))
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setBody(poll))
        server.enqueue(MockResponse().setBody("""{"command_id":"$id","claimed":false}"""))
        backend.drainFleetCommands(commands)
        backend.drainFleetCommands(commands)
        assertEquals(1, executions)
        assertEquals(5, server.requestCount)
        assertEquals(listOf("fleet-test-device", "claim", "report", "fleet-test-device", "claim"),
            (1..5).map { server.takeRequest().path!!.substringAfterLast('/') })
    }

    @Test
    fun oldResumeCannotOverrideANewerPause() = runBlocking {
        val id = "550e8400-e29b-41d4-a716-446655440000"
        server.enqueue(MockResponse().setBody("""{"commands":[{"id":"$id","command":"resume_work","target_state":"pending"}]}"""))
        server.enqueue(MockResponse().setBody("""{"command_id":"$id","claimed":true}"""))
        server.enqueue(MockResponse().setBody("""{"remote_command_revision":9,"remote_work_paused":true}"""))
        server.enqueue(MockResponse().setBody("""{"received":true}"""))
        backend.drainFleetCommands(executor)
        assertTrue(config.remoteWorkPaused)
        assertEquals(9L, config.remoteCommandRevision)
        repeat(3) { server.takeRequest() }
        assertEquals("failed", JSONObject(server.takeRequest().body.readUtf8()).getString("state"))
    }

    @Test
    fun lifecycleCommandsReuseConfigFlags() {
        config.remoteWorkPaused = false
        val paused = executor.execute("pause_work", JSONObject())
        assertEquals("acked", paused.ackState)
        assertTrue(config.remoteWorkPaused)

        val resumed = executor.execute("resume_work", JSONObject())
        assertEquals("acked", resumed.ackState)
        assertFalse(config.remoteWorkPaused)

        val locked = executor.execute("system_lockout", JSONObject().put("reason", "stolen"))
        assertEquals("acked", locked.ackState)
        assertTrue(config.systemLockout)
        assertEquals("stolen", config.systemLockoutReason)

        executor.execute("system_unlock", JSONObject())
        assertFalse(config.systemLockout)
    }

    @Test
    fun unknownAndContentCommandsNeverExecute() {
        val unknown = executor.execute("rm_rf", JSONObject().put("payload", "/"))
        assertEquals("unsupported", unknown.ackState)
        assertEquals("UNKNOWN", unknown.reasonCode)
        assertEquals(null, unknown.reportState)

        val publish = executor.execute("post_tiktok", JSONObject().put("content_hash", "x"))
        assertEquals("CONTROL_UNAVAILABLE", publish.reasonCode)
        assertEquals("failed", publish.reportState)
    }

    @Test
    fun queueCommandsUseOnlyTheInjectedAllowlist() {
        val fake = object : FleetCommandExecutor.QueueActions {
            override fun snapshot() = mapOf("pending" to 7, "topKinds" to mapOf("SOKO_AUDIT" to 3))
            override fun cancelRoutine() = 4
        }
        val withQueue = FleetCommandExecutor(context, config, AccessibilityActions(context), fake)
        val snapshot = withQueue.execute("queue_snapshot", JSONObject())
        assertEquals("done", snapshot.reportState)
        assertEquals(7, snapshot.detail?.optInt("pending"))
        val cleared = withQueue.execute("clear_work_queue", JSONObject())
        assertEquals(4, cleared.detail?.optInt("removed"))
    }

    @Test
    fun heartbeatExportsOnlyAggregateQueueCounts() = runBlocking {
        config.operationalReportingEnabled = true
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"received":true}"""))
        val snapshot = mapOf<String, Any>(
            "queueSummary" to mapOf(
                "pending" to 9,
                "byDomain" to mapOf("SOKO" to 4, "BAD" to 1),
                "topKinds" to mapOf("SOKO_AUDIT" to 2),
                "needsReview" to 3,
                "secret" to "must-not-leave-device",
            )
        )
        assertTrue(backend.heartbeat(snapshot))
        val body = JSONObject(server.takeRequest().body.readUtf8())
        val queue = body.getJSONObject("queue_summary")
        assertEquals(9, queue.getInt("pending"))
        assertEquals(4, queue.getJSONObject("by_domain").getInt("SOKO"))
        assertEquals(2, queue.getJSONObject("top_kinds").getInt("SOKO_AUDIT"))
        assertEquals(3, queue.getInt("needs_review"))
        assertFalse(queue.has("secret"))
        assertFalse(body.toString().contains("must-not-leave-device"))
    }

    @Test
    fun consentGatesBlockPollingAndWrites() = runBlocking {
        config.configSyncEnabled = false
        assertTrue(backend.pendingFleetCommands().isEmpty())
        assertFalse(backend.acknowledgeFleetCommand("cmd-1", "acked"))
        assertEquals(0, server.requestCount)
    }
}
