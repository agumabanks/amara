package co.sanaa.agent.modules
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class WhatsAppReplyStoreTest {
    @Test fun usefulDraftSurvivesRestartAndCannotChangeOnRetry() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_reply_drafts.db")
        WhatsAppReplyStore(c).use { it.bind("event",JSONObject("{\"messages\":[\"Office Chair — UGX 90,000.\"]}")) }
        WhatsAppReplyStore(c).use { s ->
            val result=s.bind("event",JSONObject("{\"messages\":[\"Changed answer\"]}"))
            assertEquals("Office Chair — UGX 90,000.",WhatsAppReplyDraftPolicy.messages(result).single())
        }
    }
    @Test fun legacyEmptyDraftCanBeRepairedButLegacyCoercedObjectRemainsReviewOnly() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_reply_drafts.db")
        WhatsAppReplyStore(c).use { s ->
            s.writableDatabase.execSQL("INSERT INTO drafts VALUES('empty','{ \"messages\": [] }',1)")
            s.bind("empty",JSONObject("{\"messages\":[\"Hi. How can I help you today?\"]}"))
            assertTrue(WhatsAppReplyDraftPolicy.usable(s.get("empty")!!))
            s.writableDatabase.execSQL("INSERT INTO drafts VALUES('coerced','{\"messages\":[{}]}',1)")
            try { s.bind("coerced",JSONObject("{\"messages\":[\"Changed\"]}"));fail("May already have been dispatched by the legacy parser") }
            catch(_:IllegalArgumentException) { }
            assertTrue(s.get("coerced")!!.getJSONArray("messages").get(0) is JSONObject)
        }
    }
    @Test fun malformedModelOutputCannotBecomeJsonAsCustomerText() {
        assertFalse(WhatsAppReplyDraftPolicy.usable(JSONObject("{\"messages\":[{},null,7,\" \"],\"reply\":{}}")))
        assertTrue(WhatsAppReplyDraftPolicy.repairableEmpty(JSONObject("{\"messages\":[]}")))
        assertFalse(WhatsAppReplyDraftPolicy.repairableEmpty(JSONObject("{\"messages\":[{}]}")))
        assertEquals(listOf("Useful answer"),WhatsAppReplyDraftPolicy.messages(JSONObject("{\"reply\":\"Useful answer\"}")))
    }
}
