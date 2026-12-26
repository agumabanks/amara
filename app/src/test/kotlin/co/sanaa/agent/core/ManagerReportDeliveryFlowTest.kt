package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.work.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.*

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class ManagerReportDeliveryFlowTest {
    @Test fun retainedUpdateSurvivesOutboxRestartAndUncertainDeliveryUntilVerified() {
        val c=ApplicationProvider.getApplicationContext<Context>()
        for(name in listOf("manager_digest","manager_report_outbox"))c.getSharedPreferences(name,0).edit().clear().commit()
        val now=ZonedDateTime.of(2026,10,15,18,0,0,0,ZoneId.of("Africa/Kampala")).toInstant().toEpochMilli()
        val digest=ManagerDigest(c)
        assertTrue(digest.retain("customer-question","shop","","Needs delivery approval",now))
        val (key,rows)=digest.due("shop","manager","daily",18,4,ZoneId.of("Africa/Kampala"),now)!!
        val item=ManagerReportWork.from("manager","digest:$key","Update")!!
        item.payload.put("shop_scope","shop").put("digest_key",key).put("digest_rows",JSONArray(rows))
        assertFalse(ManagerReportOutbox(c).enqueue(item) { WorkQueue.OfferResult.REJECTED_CAP })
        var restored:JSONObject?=null
        assertEquals(1,ManagerReportOutbox(c).flush { restored=it.payload;WorkQueue.OfferResult.ACCEPTED })
        digest.queued(key)
        for(outcome in listOf(SideEffectOutcome.Uncertain("unproven"),SideEffectOutcome.Failed("offline"),
            SideEffectOutcome.Rejected("paused"),SideEffectOutcome.DuplicateBlocked(SideEffectState.UNCERTAIN))) {
            ManagerDigest(c).observeDelivery(restored!!,outcome)
            assertFalse(c.getSharedPreferences("manager_digest",0).contains(key))
        }
        ManagerDigest(c).observeDelivery(restored!!,SideEffectOutcome.DuplicateBlocked(SideEffectState.VERIFIED))
        assertTrue(c.getSharedPreferences("manager_digest",0).contains(key))
        assertTrue(JSONObject(c.getSharedPreferences("manager_digest",0).getString(rows.single(),null)!!).optBoolean("included"))
        assertEquals(listOf("Needs delivery approval"),ManagerDigest(c).preview("shop","new-manager"))
        assertTrue(ManagerDigest(c).preview("other-shop","manager").isEmpty())
    }
}
