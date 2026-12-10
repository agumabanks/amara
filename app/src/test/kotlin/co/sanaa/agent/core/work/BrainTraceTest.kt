package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.SecureConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Brain traces must be privacy-safe: allowlisted metadata only, no message text. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BrainTraceTest {
    private lateinit var context: Context
    private lateinit var outbox: AgentEventOutbox

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        context.getSharedPreferences("amara_event_binding", 0).edit().clear().commit()
        outbox = AgentEventOutbox(context) { co.sanaa.agent.core.TerminalShopIdentity(254, 24, "Shop", Long.MAX_VALUE, "assertion") }
        // Bind the shop so trace events are PENDING (otherwise WAITING_SHOP).
        context.getSharedPreferences("amara_event_binding", 0).edit()
            .putLong("revision", 1L)
            .putString("scope", "254:24")
            .commit()
    }

    @Test
    fun recordsAllowlistedDecisionMetadata() {
        val ok = BrainTrace.record(
            outbox = outbox,
            kind = "decision", step = "decided", traceParent = "work-123",
            channel = "whatsapp", decision = "send", outcome = "done",
            messageCount = 2, confidence = 78, durationBucket = "1s_10s",
        )
        assertTrue(ok)
        val pending = outbox.pending()
        assertTrue(pending.isNotEmpty())
        val event = pending.first().second
        assertTrue(event.getString("event_type") == "brain.decision")
        assertTrue(event.getJSONObject("facts").getInt("message_count") == 2)
        assertTrue(event.getJSONObject("facts").getString("trace_step") == "decided")
    }

    @Test
    fun rejectsUnknownKindsAndSteps() {
        assertFalse(BrainTrace.record(outbox, kind = "reverse_shell", step = "started"))
        assertFalse(BrainTrace.record(outbox, kind = "work", step = "read_customer_message"))
    }

    @Test
    fun neverStoresFreeFormTextInFacts() {
        // A "message" kind is allowed, but only counts/channel — never text.
        val ok = BrainTrace.record(outbox, kind = "message", step = "prepared",
            channel = "whatsapp", messageCount = 3)
        assertTrue(ok)
        val facts = outbox.pending().first().second.getJSONObject("facts").toString()
        assertFalse(facts.contains("hello"))
        assertFalse(facts.contains("text"))
    }
}
