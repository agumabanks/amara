package co.sanaa.agent.modules

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class UnsentDraftRevisionTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    private fun draft(text:String,hash:String)=JSONObject().put("messages",org.json.JSONArray().put(text)).put("draft_context_hash",hash)
    @Before fun reset() { context.deleteDatabase("amara_reply_drafts.db") }
    @Test fun revisionPreservesOriginalAndSurvivesRestart() {
        val old=draft("Original answer","old");val fresh=draft("Current answer","fresh")
        WhatsAppReplyStore(context).use {
            it.bind("shop:inquiry",old)
            assertTrue(it.reviseUnsent("shop:inquiry",old,fresh,{true},2000))
        }
        WhatsAppReplyStore(context).use {
            assertEquals(fresh.toString(),it.get("shop:inquiry").toString())
            it.readableDatabase.rawQuery("SELECT payload FROM draft_revisions WHERE event_key=?",arrayOf("shop:inquiry")).use { c ->
                assertTrue(c.moveToFirst());assertEquals(old.toString(),c.getString(0));assertFalse(c.moveToNext())
            }
        }
    }
    @Test fun deniedEffectGuardAndStaleCallerCannotReplaceDraft() {
        WhatsAppReplyStore(context).use {
            val old=draft("Original answer","old");val fresh=draft("Current answer","fresh")
            it.bind("shop:inquiry",old)
            assertFalse(it.reviseUnsent("shop:inquiry",old,fresh,{false}))
            assertTrue(it.reviseUnsent("shop:inquiry",old,fresh,{true}))
            assertFalse(it.reviseUnsent("shop:inquiry",old,draft("Another","third"),{true}))
            assertEquals(fresh.toString(),it.get("shop:inquiry").toString())
        }
    }
    @Test fun revisionsAreBoundedAndOtherInquiryIsUntouched() {
        WhatsAppReplyStore(context).use {
            var old=draft("Answer0","zero");it.bind("a",old);it.bind("b",old)
            repeat(2) { n ->
                val fresh=draft("Answer"+n,"hash"+n)
                assertTrue(it.reviseUnsent("a",old,fresh,{true}));old=fresh
            }
            assertFalse(it.reviseUnsent("a",old,draft("Answer3","third"),{true}))
            assertEquals("zero",it.get("b")!!.getString("draft_context_hash"))
        }
    }
}
