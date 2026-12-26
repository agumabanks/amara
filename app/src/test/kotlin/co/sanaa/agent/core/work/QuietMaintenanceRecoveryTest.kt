package co.sanaa.agent.core.work
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class QuietMaintenanceRecoveryTest {
    @Test fun oldOrphanIsHeldUnknownWhileRecentActionAndOriginalEvidenceRemain() {
        val context=ApplicationProvider.getApplicationContext<Context>();context.deleteDatabase(AmaraMemory.DATABASE_NAME)
        AmaraMemory(context).use { memory ->
            fun insert(key:String,at:Long) = memory.writableDatabase.execSQL(
                "INSERT INTO side_effect_transactions(idempotency_key,created_at,updated_at,capability,target,content_hash,state,evidence) VALUES(?,?,?,?,?,?,?,?)",
                arrayOf<Any>(key,at,at,"reply_whatsapp","bound-target","original-hash","ACTING","original-screen-proof"))
            insert("old",100);insert("recent",9000)
            assertEquals(1,memory.holdStaleOrphanTransactions(5000,10000))
            val old=memory.findSideEffectTransaction("old")!!
            assertEquals(SideEffectState.UNCERTAIN,old.state)
            assertEquals("original-hash",old.contentHash)
            assertTrue(old.evidence.contains("original-screen-proof"))
            assertEquals(SideEffectState.ACTING,memory.findSideEffectTransaction("recent")!!.state)
            assertEquals(0,memory.holdStaleOrphanTransactions(5000,11000))
        }
    }
    @Test fun promotionalHousekeepingCannotHideAnUnansweredCustomer() {
        val context=ApplicationProvider.getApplicationContext<Context>();context.getSharedPreferences("work_blockers",0).edit().clear().commit()
        val blockers=WorkBlockers(context)
        blockers.flag("failure:WA_REPLY_INBOUND:customer","Customer reply","Could not verify pickup",now=100)
        blockers.flag("failure:TIKTOK_POST_PUBLISH:account","TikTok post","Old preparation failed",now=100)
        assertEquals(1,blockers.retireOwnerBacklog(500,emptySet(),promotionalOnly=true))
        assertEquals(1,blockers.rows().size)
        assertTrue(blockers.rows().single()["task"].toString().contains("Customer"))
    }
}
