package co.sanaa.agent.modules

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class TikTokCommentInboxScopeTest {
    @Test fun restartPreservesCaptureBindingAndReplayCannotReplaceIt() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("tiktok_comment_inbox.db")
        val comment=TikTokCommentNotifications.Comment("example","How much is this?")
        TikTokCommentInbox(context).use { assertTrue(it.add("one",comment,100,"708:128","@sanaamedia")) }
        TikTokCommentInbox(context).use {
            assertFalse(it.add("one",comment,200,"319:37","@soko24.co"))
            val row=it.get("one")!!
            assertEquals("708:128",row.getString("shop_scope"))
            assertEquals("@sanaamedia",row.getString("account_handle"))
            assertEquals("NEW",row.getString("state"))
        }
    }
    @Test fun versionTwoMigrationPreservesUnknownReservationWithoutInventingScope() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("tiktok_comment_inbox.db")
        context.openOrCreateDatabase("tiktok_comment_inbox.db",Context.MODE_PRIVATE,null).use { db ->
            db.execSQL("CREATE TABLE comments(id TEXT PRIMARY KEY,author TEXT NOT NULL,body TEXT NOT NULL,observed_at INTEGER NOT NULL,state TEXT NOT NULL,reason TEXT NOT NULL DEFAULT '',response TEXT NOT NULL DEFAULT '',reserved_at INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("INSERT INTO comments(id,author,body,observed_at,state,response,reserved_at) VALUES('old','example','How much?',100,'UNCERTAIN','Recorded reply',123)")
            db.version=2
        }
        TikTokCommentInbox(context).use {
            val row=it.get("old")!!
            assertEquals("UNCERTAIN",row.getString("state"))
            assertEquals("Recorded reply",row.getString("response"))
            assertEquals("",row.getString("shop_scope"));assertEquals("",row.getString("account_handle"))
            it.readableDatabase.rawQuery("SELECT reserved_at FROM comments WHERE id='old'",null).use { c ->
                assertTrue(c.moveToFirst());assertEquals(123,c.getInt(0))
            }
            assertFalse(it.reserve("old","Different reply"))
        }
    }
}
