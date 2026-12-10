package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HealthSnapshotOutboxTest {
    @Test fun operationalAlertsStripPrivateExtrasAndInvalidRows() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("amara_health_outbox.db")
        val row=JSONObject().put("issue_id",java.util.UUID.randomUUID().toString()).put("kind","TIKTOK_POST_PUBLISH")
            .put("reason_code","UI_MISMATCH").put("status","open").put("count",3).put("last_seen","2026-09-30T10:00:00Z")
            .put("chat","customer secret").put("caption","ad secret")
        HealthSnapshotOutbox(context).use { store ->
            store.enqueue(JSONObject().put("operational_alerts",org.json.JSONArray().put(row).put(JSONObject().put("chat","bad"))))
            val safe=store.pending().single().second.getJSONArray("operational_alerts")
            assertEquals(1,safe.length());assertFalse(safe.toString().contains("secret"));assertEquals(3,safe.getJSONObject(0).getInt("count"))
        }
    }
    @Test fun snapshotsKeepCaptureTimeAcrossRestartAndLeaveOnlyWhenAcknowledged() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("amara_health_outbox.db")
        val id = HealthSnapshotOutbox(context).use {
            it.enqueue(JSONObject().put("battery_level", 60).put("private_message", "customer detail"), 1_700_000_000_000L)
        }
        HealthSnapshotOutbox(context).use {
            val saved = it.pending().single()
            assertEquals(id, saved.first)
            assertEquals("2023-11-14T22:13:20Z", saved.second.getString("observed_at"))
            assertFalse(saved.second.has("private_message"))
            it.acknowledge("unrelated")
            assertEquals(1, it.count())
            it.acknowledge(id)
            assertEquals(0, it.count())
        }
    }

    @Test fun prolongedOutageKeepsStorageBoundedAndPreservesNewestSamples() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("amara_health_outbox.db")
        HealthSnapshotOutbox(context).use { store ->
            repeat(1442) { store.enqueue(JSONObject().put("pending_tasks", it), it.toLong()) }
            assertEquals(1440, store.count())
            assertEquals(2, store.pending(1).single().second.getInt("pending_tasks"))
            store.clear()
            assertEquals(0, store.count())
        }
    }
}
