package co.sanaa.agent.actions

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
class YouTubeTextEntryGuardTest {
    private lateinit var context:Context
    @Before fun setup() {
        context=ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("work_blockers",0).edit().clear().commit()
    }
    @Test fun genericYouTubeAndStudioFieldsRejectUrlsBeforeAnyWrite() {
        val links=listOf("https://soko24.co", "https://soko24.co/service/test", "soko24.co/product/test",
            "www.example.com", "ftp://example.com/path", "https://例子.中国/产品", "192.168.1.1/x")
        var writes=0
        for(pkg in listOf("com.google.android.youtube","com.google.android.apps.youtube.creator"))for(link in links) {
            assertFalse(YouTubeTextEntryGuard(context).write(pkg,"Public copy $link") { writes++;true })
        }
        assertEquals(0,writes)
        val row=JSONObject(context.getSharedPreferences("work_blockers",0).getString("youtube:unclassified-text-link",null)!!)
        assertEquals("LINK_BLOCKED",row.getString("failure_class"))
        assertFalse(row.toString().contains("soko24.co"))
        assertFalse(row.toString().contains("例子"))
    }
    @Test fun linkFreeCopyAndPhoneCtaPassUnchangedAndPreserveWriteFailure() {
        val text="Quality aprons. Search Soko 24. WhatsApp +256700000000"
        var observed=""
        assertTrue(YouTubeTextEntryGuard(context).write("com.google.android.youtube",text) { observed=text;true })
        assertEquals(text,observed)
        assertFalse(YouTubeTextEntryGuard(context).write("com.google.android.youtube",text) { false })
        assertFalse(context.getSharedPreferences("work_blockers",0).contains("youtube:unclassified-text-link"))
    }
    @Test fun otherAppsKeepTheirExactUrlContent() {
        val text="https://soko24.co/service/example"
        for(pkg in listOf("com.whatsapp","com.whatsapp.w4b","com.zhiliaoapp.musically","com.twitter.android")) {
            var writes=0
            assertTrue(YouTubeTextEntryGuard(context).write(pkg,text) { writes++;true })
            assertEquals(1,writes)
            assertTrue(YouTubeTextEntryGuard.allowed(pkg,text))
        }
    }
}
