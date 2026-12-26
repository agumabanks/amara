package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class OwnerGroupRetryQueueTest {
    @Test fun retryIsAnAtomicSingleAdmissionAndPreservesOriginalContentAndAttemptHistory() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("amara_work_queue.db")
        val key="owner-group-batch:request:group"
        val payload=JSONObject().put("group_id","group").put("owner_group_batch",true).put("owner_command",true)
            .put("message","Original approved content").put("shop_scope","1:2").toString()
        WorkQueue(context).use { q ->
            q.writableDatabase.execSQL("INSERT INTO work_items(dedupe_key,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,created_at,status,attempt) VALUES(?,'WHATSAPP','WA_BROADCAST',?,100,1,45,1000,'COMPLETED',1)",arrayOf(key,payload))
            assertFalse(q.retryUnsentOwnerGroup(key,"wrong-group",2000))
            assertTrue(q.retryUnsentOwnerGroup(key,"group",2000))
            assertFalse(q.retryUnsentOwnerGroup(key,"group",3000))
        }
        WorkQueue(context).use { q ->
            q.readableDatabase.rawQuery("SELECT status,payload,created_at,attempt,not_before FROM work_items WHERE dedupe_key=?",arrayOf(key)).use {
                assertTrue(it.moveToFirst());assertEquals("PENDING",it.getString(0));assertEquals(payload,it.getString(1))
                assertEquals(1000L,it.getLong(2));assertEquals(2,it.getInt(3));assertEquals(2000L,it.getLong(4))
            }
            q.writableDatabase.execSQL("UPDATE work_items SET status='IN_FLIGHT' WHERE dedupe_key=?",arrayOf(key))
            assertFalse(q.retryUnsentOwnerGroup(key,"group",4000))
            q.writableDatabase.execSQL("UPDATE work_items SET status='COMPLETED' WHERE dedupe_key=?",arrayOf(key))
            repeat(25) { index -> q.writableDatabase.execSQL("INSERT INTO work_items(dedupe_key,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,created_at,status) VALUES(?,'WHATSAPP','WA_BROADCAST','{}',100,1,45,1000,'PENDING')",arrayOf("capacity-$index")) }
            assertFalse(q.retryUnsentOwnerGroup(key,"group",5000))
            q.writableDatabase.delete("work_items","dedupe_key=?",arrayOf("capacity-0"))
            assertTrue(q.retryUnsentOwnerGroup(key,"group",6000))
        }
    }
}
