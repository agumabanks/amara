package co.sanaa.agent.core
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.*
@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class ManagerDigestTest {
    private fun reset():ManagerDigest { val c=ApplicationProvider.getApplicationContext<Context>();c.getSharedPreferences("manager_digest",0).edit().clear().commit();return ManagerDigest(c) }
    private val zone=ZoneId.of("Africa/Kampala")
    private val now=ZonedDateTime.of(2026,10,15,18,0,0,0,zone).toInstant().toEpochMilli()
    @Test fun onlyOneSummaryPerPeriodAndNeverToAnotherShopOrManager() {
        val d=reset();assertFalse(d.retain("one","","","body",now))
        assertTrue(d.retain("one","shop","manager","Decision ASK-123",now))
        assertNull(d.due("shop","manager","off",18,4,zone,now))
        assertNull(d.due("shop","manager","daily",19,4,zone,now))
        val due=d.due("shop","manager","daily",18,4,zone,now)!!
        assertEquals(1,due.second.size);d.accepted(due.first,due.second)
        assertNull(d.due("shop","manager","daily",18,4,zone,now))
        assertEquals(listOf("Decision ASK-123"),d.preview("shop","manager"))
        assertTrue(d.preview("another-shop","manager").isEmpty())
        assertEquals(listOf("Decision ASK-123"),d.preview("shop","another-manager"))
    }
    @Test fun scheduledSummaryWithWaitingDecisionsKeepsItsDigestIdentity() {
        assertFalse(ManagerDigest.isUrgentDecision("digest:daily-summary",true))
        assertFalse(ManagerDigest.isUrgentDecision("consultation-result:case",true))
        assertFalse(ManagerDigest.isUrgentDecision("consultation-clarify:case",true))
        assertTrue(ManagerDigest.isUrgentDecision("wa-inbound:customer-event",true))
        assertFalse(ManagerDigest.isUrgentDecision("recovery:network",false))
    }
    @Test fun disabledDestinationAndFailedDeliveryKeepUpdatesVisible() {
        val d=reset()
        assertTrue(d.retain("issue","shop","","Customer needs a decision",now))
        assertEquals(listOf("Customer needs a decision"),d.preview("shop","new-manager"))
        val due=d.due("shop","new-manager","daily",18,4,zone,now)!!
        d.queued(due.first)
        assertNull(d.due("shop","new-manager","daily",18,4,zone,now))
        val prefs=ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("manager_digest",0)
        assertFalse(prefs.contains(due.first))
        assertFalse(org.json.JSONObject(prefs.getString(due.second.single(),null)!!).optBoolean("included"))
        val next=d.due("shop","new-manager","daily",18,4,zone,now+86_400_000L)!!
        assertEquals(due.second,next.second)
        d.delivered(next.first,next.second)
        assertTrue(prefs.contains(next.first))
        assertTrue(org.json.JSONObject(prefs.getString(due.second.single(),null)!!).optBoolean("included"))
    }
    @Test fun weeklySummaryRespectsSelectedDay() {
        val d=reset()
        assertNull(d.due("shop","manager","weekly",18,5,zone,now))
        assertNotNull(d.due("shop","manager","weekly",18,4,zone,now))
    }
    @Test fun decisionBudgetSurvivesRestartAndDoesNotMultiplyRetries() {
        val d=reset()
        for(i in 1..3)assertTrue(d.decisionAllowed("event$i","shop","manager",now))
        assertTrue(d.decisionAllowed("event1","shop","manager",now))
        assertFalse(ManagerDigest(ApplicationProvider.getApplicationContext()).decisionAllowed("event4","shop","manager",now))
        assertTrue(d.decisionAllowed("event4","other-shop","manager",now))
        assertTrue(d.decisionAllowed("event4","shop","manager",now+7*3_600_000L))
    }
    @Test fun aCompletedTaskIsNeverCountedAsASentReply() {
        val d=reset();val body=d.body(mapOf("work:DONE" to 100,"delivery:reply_whatsapp_VERIFIED" to 2,"reply:already_answered" to 7,"delivery:post_tiktok_VERIFIED" to 3),0)
        assertTrue(body.contains("replies delivered: 2"));assertTrue(body.contains("publications: 3"));assertFalse(body.contains("100"))
    }
}
