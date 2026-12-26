package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.actions.WhatsAppSessionGuard
import co.sanaa.agent.core.ChatStore
import co.sanaa.agent.core.ClientInquiryCoverage
import co.sanaa.agent.core.Commitment
import co.sanaa.agent.core.CommitmentStore
import co.sanaa.agent.core.work.sources.MeetingReminderSource
import co.sanaa.agent.core.work.sources.WhatsAppFollowUpSource
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class WhatsAppSessionHistoryTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val world = WorldSnapshot(false, false, 80, ThermalState.NORMAL, true, 12, false, 0, 0, 0)
    private val scope = "12:34"
    private val prefs get() = context.getSharedPreferences("whatsapp_session_review", Context.MODE_PRIVATE)

    @Before fun reset() {
        assertTrue(prefs.edit().clear().commit())
        WhatsAppSessionGuard.invalidateHome()
    }

    private fun reviewed(at: Long) {
        assertTrue(prefs.edit().remove("incident").putLong("reviewed_at", at).commit())
    }

    @Test fun oldInquiryCannotBecomeNewWorkOrHideAFreshLead() = runBlocking {
        val now = System.currentTimeMillis()
        val cutoff = now - 6 * 3_600_000L
        ClientInquiryCoverage(context).use { coverage -> ChatStore(context).use { chats ->
            fun lead(id: String, inbound: Long, answered: Long) {
                val key = "$scope:$id"
                coverage.observed(key, scope, id, inbound, inbound)
                coverage.answered(key, "Synthetic answer", answered)
                chats.updateSummary(key, "A buyer requested details", "DISCOVERY")
            }
            // Fill the default page. Later replies cannot renew an original inquiry.
            repeat(50) { lead("old$it", cutoff - it, cutoff + 1_000L) }
            val source = WhatsAppFollowUpSource(chats, coverage = coverage, shopScope = { scope })
            assertTrue(source.propose(world).any { it.kind == WorkKind.WA_FOLLOWUP })
            val old = coverage.row("$scope:old0")!!
            reviewed(cutoff)
            assertFalse(coverage.followUpEligible(old, now))
            assertTrue(source.propose(world).isEmpty())
            assertEquals("WAITING_CLIENT", coverage.row("$scope:old0")!!.getString("state"))
            assertEquals(50, coverage.due(scope, now).size)
            lead("new", cutoff + 2_000L, cutoff + 3_000L)
            val fresh = source.propose(world).single()
            assertEquals(WorkKind.WA_FOLLOWUP, fresh.kind)
            assertEquals("new", fresh.payload.getString("coverage_source"))
            assertTrue(prefs.edit().putString("incident", "new_loss").commit())
            assertTrue(source.propose(world).isEmpty())
            assertFalse(coverage.followUpEligible(coverage.row("$scope:new")!!, now))
            reviewed(now)
            assertFalse(coverage.followUpEligible(coverage.row("$scope:new")!!, now))
        } }
    }

    @Test fun editedMeetingsStayHeldAcrossReviewAndAQueuedReminderCannotClaim() = runBlocking {
        val now = System.currentTimeMillis()
        val cutoff = now - 60_000L
        val source = MeetingReminderSource(context) { true }
        CommitmentStore(context).use { store ->
            fun meeting(id: String, at: Long) = Commitment(
                id, "$scope:customer", JSONArray().put(JSONObject().put("target", "Synthetic buyer")),
                "meeting", "Review order", at, "Africa/Kampala", "tomorrow", JSONArray(),
                CommitmentStore.Confirmation.AGREED, "", "", "", 5, 0, "customer", 0, 0)
            repeat(5) { assertTrue(store.upsert(meeting("old$it", now + 60_000L))) }
            store.writableDatabase.execSQL("UPDATE commitments SET created_at=?", arrayOf(cutoff))
            assertEquals(5, source.propose(world).size)
            reviewed(cutoff)
            assertTrue(store.upsert(store.byId("old0")!!.copy(subject = "Updated order")))
            val edited = store.byId("old0")!!
            assertEquals(cutoff, edited.createdAt)
            assertTrue(source.propose(world).isEmpty())
            assertFalse(store.claimReminder(edited.id, edited.revision, 1, edited.agreedAt - 300_000L))
            assertTrue(store.remindersFor(edited.id).isEmpty())
            assertTrue(store.upsert(meeting("fresh", now + 120_000L)))
            val queued = source.propose(world).single()
            assertEquals("fresh", queued.payload.getString("commitment_id"))
            assertTrue(prefs.edit().putString("incident", "new_loss").commit())
            assertTrue(source.propose(world).isEmpty())
            assertFalse(store.claimReminder("fresh", 0, 1, queued.payload.getLong("due_at")))
            reviewed(System.currentTimeMillis())
            assertFalse(store.claimReminder("fresh", 0, 1, queued.payload.getLong("due_at")))
            assertTrue(store.remindersFor("fresh").isEmpty())
        }
    }
}
